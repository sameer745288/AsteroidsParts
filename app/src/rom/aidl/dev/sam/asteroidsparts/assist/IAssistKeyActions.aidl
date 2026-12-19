package dev.sam.asteroidsparts.assist;

// Private same-ROM interface, implemented in system_server and handed only to the bound
// AsteroidsParts service. Append methods and constants only. Every call that acts needs a fresh
// physical key release and the current user. One release allows one call. Apps and Wallet wake the
// screen and open after the user unlocks it. Camera opens in secure mode over a lock screen.
// Everything else needs an unlocked awake screen.
interface IAssistKeyActions {
    const int RESULT_ACCEPTED = 0;
    const int RESULT_ALREADY_SET = 1;
    // The app, default role holder or service is missing.
    const int RESULT_UNAVAILABLE = 2;
    // No key release allows this call any more, or the session ended.
    const int RESULT_STALE = 3;
    const int RESULT_USER_UNAVAILABLE = 4;
    const int RESULT_DISPLAY_ASLEEP = 5;
    const int RESULT_KEYGUARD = 6;
    const int RESULT_DO_NOT_DISTURB = 7;
    const int RESULT_FIXED_VOLUME = 8;
    const int RESULT_DENIED = 9;
    const int RESULT_FAILED = 10;

    const int ACTION_CAMERA = 1;
    const int ACTION_WALLET = 2;
    const int ACTION_ASSISTANT = 3;
    const int ACTION_SCREENSHOT = 4;
    const int ACTION_HOME = 5;
    const int ACTION_BACK = 6;
    const int ACTION_RECENTS = 7;
    const int ACTION_NOTIFICATIONS = 8;

    // Opens one exported launcher activity or alias of the current user.
    int launchApp(String packageName, String className);
    int perform(int action);

    // AudioManager.RINGER_MODE_* as the volume panel shows it. Reading needs no key release.
    int getSoundMode();
    int setSoundMode(int mode);
}
