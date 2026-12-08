# Cellular call playback (Phase 6C)

The Clover reference CallReceiverService uses Telecom InCallService, contact/application lookup and an optional ringtone frame source. This phase deliberately uses Android's public TelephonyCallback for debug testing of global cellular call playback. It does not request the dialer role, read numbers, or read call logs. The permanent Kotlin monitor is separate from its opt-in debug foreground service.

- Grant phone-state permission and start the call monitor in diagnostics. Disable Clover's own call animation but leave its master enabled for the temporary adapter.
- The default voice subscription is selected when monitoring starts. Restart monitoring after a SIM/default-voice change. Other subscriptions, VoIP, contact overrides and ringtone metadata synchronization are not implemented here.
- DataStore stores the global call toggle, fallback pattern, reverse flag and ringtone-sync preference. The sync preference is saved but only the fallback is played for now.
- RINGING begins repeating the chosen animation; IDLE or OFFHOOK cancels playback, including a pending wait for the controller. Duplicate state callbacks do not restart playback. Master switch, battery saver and settings changes cancel the old request. If still ringing when allowed again, playback can resume.
- Each cycle has bounded wake-lock and playback timeout, and releases the transport and controller lock. It does not preempt another owner; a busy output may delay or time out a cycle. Future feature priority arbitration will improve this.
- The debug service is not started automatically at boot and is not packaged in release. Actual Android event delivery, physical playback and cleanup require phone verification.
- Do not log caller identity; the monitor logs only call state and playback results.
