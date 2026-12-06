# Details

Back to the [README](../README.md).

## Screens

Rendered from the app's current development code, with made-up demo text. Not device screenshots.

| | |
|---|---|
| ![Rooms list with fictional demo rooms](screenshots/preview-rooms.png) | ![Room chat with fictional demo messages](screenshots/preview-chat.png) |
| ![Shared files list with fictional demo files](screenshots/preview-files.png) | ![Settings with Feel and Accent color in one card](screenshots/preview-settings.png) |

## How it works

Native Android app for HomeRoom, the self-hosted shared chat space. Kotlin, standard Android UI toolkit (RecyclerView, Material 3), OkHttp for the HomeRoom server API. Connects to your own server over HTTPS.

## Privacy

Outside requests: push notifications through Firebase Cloud Messaging (Google) and an optional update check against the project's GitHub releases page. Push messages carry a room ID, an event ID and a message sequence number. The sequence number is the server's running count of all messages, so Google can see roughly how many messages the whole server handles and when, not just the ones sent to this phone. No message text, room names or sender names pass through Google. The app fetches the content from your server on the device when a push arrives. Google's FCM service also sees delivery timing and this device's Firebase installation ID and push token.

There are no analytics, no tracking, and no ads.

## Building

    HOMEROOM_KEYSTORE=/path/to/keystore HOMEROOM_KEYSTORE_PASS_FILE=/path/to/passfile \
      ./gradlew assembleRelease

Without those variables it falls back to ~/build/homeroom.keystore and
~/build/keystore.pass. Debug builds need no signing setup.

### Visual regression checks

Run `gradle testDebugUnitTest`. Robolectric runs the native Android view
measurement/drawing checks and writes Chats and Room PNGs to
`app/build/native-previews/`. These use sample data, not a live server.
A real phone must still check enrollment, API requests, sending, push delivery,
launcher masking and system launch behavior. Android 12+ controls the system
starting window; the app uses an empty matching background, no branded splash,
and removes its exit animation immediately.

## License

GPLv3
