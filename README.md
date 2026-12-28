<p align="center"><img src="icon.png" width="160" alt="Amadeus icon: a fermata whose dot looks to the right"></p>

# Amadeus

A sheet-music reader for Android that turns the page when you flick your head, so your hands
stay on the instrument.

<p align="center">
  <img src="docs/library.png" width="300" alt="The library, with the last score ready to go on with">
  <img src="docs/reader.png" width="300" alt="A page of music filling the screen">
</p>
<p align="center">
  <img src="docs/gestures.png" width="608" alt="Choosing and trying a gesture">
</p>

- **Turn pages** with a head flick, your mouth, a wink or blinks; with a Bluetooth pedal; or by
  tapping the left or right of the page.
- **Half-page turns** bring the next page in at the top while you finish the bottom, joined between
  two lines of music.
- **Two pages side by side** when the screen is wide enough.
- **Parchment, white or dark paper**, and empty margins trimmed if you like.
- **Private.** Your face is read on the device, nothing is recorded, and the app has no permission to
  use the internet.

The little fermata in the corner is live. Its dot follows your head, its arc fills as a gesture
builds, and the dot goes when the camera can't see you.

## Install

Download `amadeus-<version>.apk` from [Releases](https://github.com/joshuamontierth/amadeus/releases)
and open it on your tablet or phone. It needs Android 8.0 or later, an ARM device and a front camera.

## How a gesture is recognised

```
front camera ─► FaceReader ─► GestureEngine ─► page turn
                (MediaPipe)    ├ FlickDetector
                               ├ BlinkDetector
                               └ poses (mouth, wink)
                                       ▲
                               PageClock: time on this page
```

`FaceReader` runs MediaPipe's face landmark model on a crop that follows the player's face, so a
face that is small in the picture is still read, and someone else coming into view isn't.

A **head flick** is recognised by its shape, not by an angle. The head has to be still, go out
quickly, come straight back and stop. Everything is measured from where the head was just before it
moved, so it doesn't matter how you sit or where the tablet stands. These don't count:

| Movement | What gives it away |
|---|---|
| Glancing at a conductor or partner | it goes out and stays |
| Swaying, shaking the head | no stillness before, or it swings on past the middle |
| Looking down at the keys | the head goes down more than sideways |
| Looking up at the page from elsewhere | it moves toward the screen, not away |
| Turning the head in ordinary movement | it is about a third of the speed |

**Mouth** and **wink** have to be held briefly, with the head still, and are measured against how your
face normally looks. **Blinks** have to be crisp: ordinary single blinks and drooping eyelids don't count.

`PageClock` learns how long you spend on each page and asks for a clearer flick when a turn would
come early. Going straight back after a turn is made easier, so a wrong turn is quickly undone.

### How well it works

The limits were set on head movement measured from freely licensed video of musicians and people
talking, 59 minutes in all, half of it kept aside for checking. Without the page clock:

| | Accidental turns | Deliberate turns caught |
|---|---|---|
| 0.2.1 (hold your head to one side) | 94 | 77% |
| 0.3.0 (flick) | 9 | 75% |

The deliberate turns were simulated and added on top of the real movement, often while the person was
already moving. Nobody in the videos was turning pages, so expect your own numbers to differ.

## Building

```
./gradlew :app:testDebugUnitTest          # engine, page clock and page logic
./gradlew :app:connectedDebugAndroidTest  # the face model on a real portrait
./gradlew :app:assembleRelease
```

| Path | What |
|---|---|
| `gesture/` | Face signals to page turns. Plain Kotlin on its own clock |
| `camera/` | The camera and MediaPipe |
| `data/` | The library, PDF pages, settings |
| `ui/` | The three screens, in Jetpack Compose |

The ARM build crashes on x86 emulators once the camera is on: their ARM translation describes a
processor that doesn't exist, which MediaPipe trips over. Use a debug build there.

## Credits

[MediaPipe](https://github.com/google-ai-edge/mediapipe) (Apache 2.0). Typefaces:
[Besley](https://github.com/indestructible-type/Besley) and
[Hanken Grotesk](https://github.com/marcologous/hanken-grotesk) (SIL Open Font License). The portrait
in the tests is NASA's, of Eileen Collins. The sample score is Bach's, engraved with Liszt.

Amadeus is under the [MIT license](LICENSE).
