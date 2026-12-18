# Android playback checks

Use the demo APK on a test phone running Android 8 or later. No account, personal
media or network is needed. Start with low volume. Use the same APK for all checks
and note its SHA-256, the phone model, Android version and audio route.

| Action | Expected result |
| --- | --- |
| Play Dawn Signal. Seek to 9 seconds. Switch Studio to Archive. | The tune moves down one octave. The time continues and the lyric reads “The window opens” until 12 seconds. |
| Pause. Switch back. Rotate the display. | The selected source and position survive. Playback stays paused. |
| Start playback and return to the home screen. Reopen the demo. | Playback pauses when the activity stops. Returning does not restart it. |
| Play through wired headphones, then unplug them. | When Android reports a noisy-route event the player pauses. Check that music does not spill onto the speaker. |
| Repeat using Bluetooth headphones, then disconnect them. | Record whether a route event was delivered and whether playback paused. Reconnecting should not start playback by itself. |
| Play music in another app that requests permanent audio focus, keeping the demo visible in split screen. | The demo pauses. Stop the other player. The demo stays paused until you press play. |
| Enable repeat all and listen through the third track. | The queue returns to the first track and the lyrics reset. |

The demo is a foreground activity. Test background playback, notification controls
and lock-screen buttons separately in a host that owns a playback service.
The instrumentation suite exercises focus loss and activity transitions. A simulated
audio route cannot establish what comes out of a physical speaker.
