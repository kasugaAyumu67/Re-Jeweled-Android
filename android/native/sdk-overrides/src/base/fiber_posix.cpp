#if defined(__APPLE__) && !defined(_XOPEN_SOURCE)
// Darwin exposes ucontext only with a feature level set before <ucontext.h>.
#define _XOPEN_SOURCE 700
#endif

#include <rex/platform.h>
#if REX_PLATFORM_ANDROID

// Android fibers: bionic has no ucontext, so each fiber is a pthread that runs only while it holds
// running_ (a baton passed by SwitchTo). Thread-local state is per OS thread, not per fiber: see
// docs/ANDROID-PORT.md before relying on TLS across a switch.
#include <rex/platform/thread.h>

#include <cassert>
#include <memory>

namespace rex::platform {

namespace {
thread_local Fiber* g_current_fiber = nullptr;

}  // namespace

Fiber* Fiber::GetCurrent() {
  return g_current_fiber;
}

Fiber* Fiber::ConvertCurrentThread() {
  // Initialized here, in a member: only members may reach the private mutex_ and cond_.
  auto f = std::make_unique<Fiber>();
  pthread_mutex_init(&f->mutex_, nullptr);
  pthread_cond_init(&f->cond_, nullptr);
  f->is_thread_fiber_ = true;
  f->started_ = true;
  f->thread_ = pthread_self();
  f->running_ = true;
  g_current_fiber = f.get();
  return f.release();
}

Fiber* Fiber::Create(size_t stack_size, void (*entry)(void*), void* arg) {
  auto f = std::make_unique<Fiber>();
  pthread_mutex_init(&f->mutex_, nullptr);
  pthread_cond_init(&f->cond_, nullptr);
  f->entry_ = entry;
  f->arg_ = arg;
  f->stack_size_ = stack_size;
  return f.release();
}

void Fiber::WaitForTurn() {
  pthread_mutex_lock(&mutex_);
  while (!running_) {
    pthread_cond_wait(&cond_, &mutex_);
  }
  pthread_mutex_unlock(&mutex_);
}

void* Fiber::ThreadMain(void* self) {
  Fiber* f = static_cast<Fiber*>(self);
  g_current_fiber = f;
  f->WaitForTurn();
  f->entry_(f->arg_);
  // The kernel never returns from a guest fiber's entry; if it does, the thread just stops.
  assert(false && "fiber entry returned");
  return nullptr;
}

void Fiber::SwitchTo(Fiber* target) {
  Fiber* from = g_current_fiber;
  if (!target->started_) {
    pthread_attr_t attr;
    pthread_attr_init(&attr);
    pthread_attr_setstacksize(&attr, target->stack_size_);
    target->started_ = true;
    pthread_create(&target->thread_, &attr, &Fiber::ThreadMain, target);
    pthread_attr_destroy(&attr);
  }
  pthread_mutex_lock(&from->mutex_);
  from->running_ = false;
  pthread_mutex_unlock(&from->mutex_);
  pthread_mutex_lock(&target->mutex_);
  target->running_ = true;
  pthread_cond_broadcast(&target->cond_);
  pthread_mutex_unlock(&target->mutex_);
  from->WaitForTurn();
}

void Fiber::Destroy() {
  if (is_thread_fiber_) {
    if (g_current_fiber == this) {
      g_current_fiber = nullptr;
    }
    delete this;
    return;
  }
  // A created fiber's thread may still be parked in WaitForTurn: its mutex and condition variable
  // must outlive it, so the object is leaked rather than destroyed. Fibers are created per guest
  // thread, so this is bounded by the number of guest threads created.
  assert(this != g_current_fiber && "Destroy called on the currently running fiber");
}

}  // namespace rex::platform

#elif REX_PLATFORM_LINUX || REX_PLATFORM_MAC

#include <rex/platform/thread.h>

#if defined(__APPLE__)
#pragma clang diagnostic ignored "-Wdeprecated-declarations"  // Darwin deprecates the ucontext API
#endif

#include <cassert>
#include <memory>

namespace rex::platform {

namespace {
thread_local Fiber* g_current_fiber = nullptr;
}  // namespace

Fiber* Fiber::GetCurrent() {
  return g_current_fiber;
}

Fiber* Fiber::ConvertCurrentThread() {
  auto f = std::make_unique<Fiber>();
  if (getcontext(&f->context_) == -1) {
    return nullptr;
  }
  f->is_thread_fiber_ = true;
  g_current_fiber = f.get();
  return f.release();
}

Fiber* Fiber::Create(size_t stack_size, void (*entry)(void*), void* arg) {
  auto f = std::make_unique<Fiber>();
  f->entry_ = entry;
  f->arg_ = arg;
  f->stack_.resize(stack_size);

  if (getcontext(&f->context_) == -1) {
    return nullptr;
  }
  f->context_.uc_stack.ss_sp = f->stack_.data();
  f->context_.uc_stack.ss_size = f->stack_.size();
  f->context_.uc_link = nullptr;
  makecontext(&f->context_, &Fiber::Trampoline, 0);
  return f.release();
}

/*static*/ void Fiber::Trampoline() {
  Fiber* f = g_current_fiber;
  f->entry_(f->arg_);
}

void Fiber::SwitchTo(Fiber* target) {
  Fiber* from = g_current_fiber;
  g_current_fiber = target;
  swapcontext(&from->context_, &target->context_);
}

void Fiber::Destroy() {
  if (is_thread_fiber_) {
    if (g_current_fiber == this) {
      g_current_fiber = nullptr;
    }
  } else {
    assert(this != g_current_fiber && "Destroy called on the currently running fiber");
  }
  delete this;
}

}  // namespace rex::platform

#endif  // REX_PLATFORM_LINUX || REX_PLATFORM_MAC
