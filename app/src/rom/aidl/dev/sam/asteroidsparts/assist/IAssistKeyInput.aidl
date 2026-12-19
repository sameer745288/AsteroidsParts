package dev.sam.asteroidsparts.assist;

import dev.sam.asteroidsparts.assist.IAssistKeyActions;

// Private same-ROM interface. Append methods only, so an updated app still works with the
// handler in the system image. Times are SystemClock.uptimeMillis() values from the KeyEvent.
oneway interface IAssistKeyInput {
    void onKey(int deviceId, boolean down, long downTime, long eventTime, boolean canceled);

    // Sent once per connection, before its first key report.
    void attach(IAssistKeyActions actions);
}
