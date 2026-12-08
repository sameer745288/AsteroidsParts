# Contact-specific incoming call animations (Phase 6D1)

The existing Compose contact list queries local Android contacts with telephone numbers after the user grants READ_CONTACTS. Rules are saved atomically in the existing Glyph DataStore as lookup key → pattern/reverse. Phone numbers and display names are not written to settings. Native navigation uses the lookup key rather than a mutable list index. Deleting a rule restores the global pattern. Contact changes refresh when the contact UI resumes; a changed lookup key after a contact merge may require reconfiguration.

Global calls still use the default-voice TelephonyCallback. The debug host optionally requests READ_CALL_LOG (a restricted permission) in addition to READ_PHONE_STATE and READ_CONTACTS. On a single active SIM, Android's protected PHONE_STATE broadcast can provide the incoming number. Duplicate broadcasts must not erase a previously supplied number. Android's PhoneLookup provider resolves the number locally; ambiguous, private, missing or unconfigured contacts use global settings. If permission is denied/unavailable, the existing default voice callback remains usable. Restart the debug monitor after permission or SIM configuration changes. This path does not query call history or log caller identity. Number access is temporary and not included in the release manifest. The eventual privileged Telecom integration should use a scoped call identity source instead.

Test:
1. Grant Contacts access in the contact picker; save two distinct patterns, including one reverse option. Reopen and verify both persisted.
2. In diagnostics, stop the call monitor, grant optional contact identification access and restart. Keep Clover calls disabled and its Glyph master switch enabled.
3. On a single active SIM, call from each configured contact, then from an unconfigured/unknown caller. Answer/reject and ensure LEDs stop. Remove a rule and verify fallback.
4. Deny call-log access and restart the monitor; global calls should still function.
5. Run the DataStore instrumentation test separately if possible.

Remaining: real dual-SIM routing, contact identity through privileged Telecom, ringtone synchronization, priority preemption and VoIP. No native sysfs activation or production service changes in this phase.
