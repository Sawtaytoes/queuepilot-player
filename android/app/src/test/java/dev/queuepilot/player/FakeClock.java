package dev.queuepilot.player;

/** Runs the one task that waits when its time comes. */
final class FakeClock implements WaitClock {
  long now = 1_000;
  long dueAt;
  Runnable task;

  @Override
  public long now() {
    return now;
  }

  @Override
  public void later(Runnable next, long delayMs) {
    task = next;
    dueAt = now + delayMs;
  }

  @Override
  public void cancel(Runnable cancelled) {
    if (task == cancelled) task = null;
  }

  void pass(long ms) {
    long end = now + ms;
    while (task != null && dueAt <= end) {
      now = dueAt;
      Runnable due = task;
      task = null;
      due.run();
    }
    now = end;
  }
}
