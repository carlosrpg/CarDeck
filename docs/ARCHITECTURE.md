# CarDeck architecture

A customisable launcher deck for the Jaecoo J7 head unit (Android Automotive 11, API 30, portrait 1440x1920, sideloaded,
no root, no system signature). It also runs in landscape. The approved design is the prototype in `design/`
(`design/renders/*.png` to look at, `design/project/` for exact layouts, colours and icons). The prototype's behaviour is
the specification unless this file says otherwise.

What is marked **not yet seen on the car** is what we expect of it. Say so in code comments, PRs and docs; an emulator pass is not
proof for the car.

## The screen

Nothing here is the system HOME app: the car does not allow replacing it. The deck is a set of windows:

| Layer (bottom to top) | What | Rules |
|---|---|---|
| Backdrop | `BackdropActivity`: full screen, draws the wallpaper | **Never receives a touch while the deck floats:** a tap on a full-screen task brings it in front of every freeform window. Otherwise it is an ordinary page: why the deck is hidden, what is missing, and the ways out |
| App windows | Real apps (Waze, YouTube...) in freeform windows, placed exactly over their cell | **Two app windows of a layout never overlap.** Only an app opened in the centre area covers the others, on purpose |
| Panes | Our overlays: status strip, left rail, bottom dock, one for each area of built-in cards, one frame per app card, full pages | **Every pixel that is not an app window belongs to a touchable pane**, gaps included |
| Sheets | App switcher strip, editor, warning dialog | Above the panes, **between the strip and the dock**: in cover mode those two are on a higher layer, so a sheet never extends under them. A sheet or a page is `Scene.sheet`: one pane over the whole centre, kept above every other, and no app is moved while it is open. It may hold a text field: with the keyboard up the dock is not drawn, but its window stays, because a sheet whose neighbours change is made again and loses the focus. For the same reason the panes and cells under it stay as they were when it opened (`DeckService.beneath`); what the user changes there shows when it closes. A header or a cover that a new driver's side or a hidden rail leaves outside the centre is not drawn meanwhile. Only a turned screen draws them again |

An overlay swallows touches even where it is transparent, so an app's area is a real hole: no window of ours there except
the app's header and untouchable decoration (rounded corners).

Only the panes over the car's own bars (status strip, dock) are `TYPE_ACCESSIBILITY_OVERLAY`; all others are
`TYPE_APPLICATION_OVERLAY`, so the car's pop-ups stay visible over them. Window layers, not yet seen on the
car: ours 31 and 12; the car's status bar 17, navigation bar 24, toasts 28, message pop-up 29, calls and climate panels 36-40 (above
everything of ours).

### Few windows

Each new window costs time on the main thread, and many at once can take so long that Android calls the app dead. So neighbouring built-in
cards and the gaps between and around them share one window, an area (`PxRect.tiles`, pure): as large as it can be without lying over an app,
its header or what stands in an app's place. What no area reaches is a gap with a window of its own; the margin beside the centre is two
more, because of the open pixel (`DeckFrame.eye`). The areas are named by their order, so another layout moves the windows that are there.
Under a page they stay as they were, and closing it makes none.

- The windows, and so the touches, are complete at once; the cards in them come one per frame of the screen (`AreaCards`).
- A new area can come above the header of an app that is not in its cell: the header and its corners are then shown again, on top
  (`PaneHost.raise`).
- 9 to 13 windows for the presets with their apps, 6 without; `GeometryTest` keeps those numbers, and that every pixel but the eye is covered
  once for any layout.

### The car's bars

The car shows its bars whenever a freeform window is visible (not yet seen on the car). Two modes (`DeckConfig.coverBars`):
- **Cover** (default): full screen; the strip and the dock cover the car's bars and are at least as tall.
- **Fit** (chosen in the settings): everything inside the usable area, measured at run time.

The backdrop and the diagnostics page never cover the bars, so the car's Home button is there whatever happens to the deck.

The system setting `hideNavigationBar` does nothing: do not use it.

### What the deck needs to run

The overlay permission and the accessibility service (it tells which app is in front, sends Back and checks window bounds). With
either missing the deck does not float: `BackdropActivity` shows what is missing, with the exact adb command.

| Command (`adb shell ...`) | For |
|---|---|
| `appops set --user 10 com.carlosrpg.cardeck SYSTEM_ALERT_WINDOW allow` | The panes, and starting apps from the background |
| `pm grant --user 10 com.carlosrpg.cardeck android.permission.WRITE_SECURE_SETTINGS` | The app switches its own accessibility service on, and again after a force-stop; the other services stay in the list |
| `pm grant --user 10 com.carlosrpg.cardeck android.permission.DUMP` and `... PACKAGE_USAGE_STATS` | Recommended: moving an app that is already open ("App windows"). Without them the deck floats, but such an app may be refused its card. `DUMP` is also for seeing what is on the cluster: without it nothing is put there |
| `cmd notification allow_listener com.carlosrpg.cardeck/.notifications.DeckNotificationListener 10` | The media of the apps, the next turn, the notifications and the messages. Without it: only the car's own media |
| `pm grant --user 10 com.carlosrpg.cardeck android.permission.ACCESS_COARSE_LOCATION`, the same with `ACCESS_FINE_LOCATION` and `ACCESS_BACKGROUND_LOCATION` | The weather, the way of the trips, and the GPS speed as one more reason to refuse. Without them: none |
| `pm grant --user 10 com.carlosrpg.cardeck android.permission.RECORD_AUDIO` | Dictation and the Voice button without QuickSettings, through the system's speech recogniser |
| `appops set --user 10 com.carlosrpg.cardeck REQUEST_INSTALL_PACKAGES allow` | Updates: CarDeck may hand a new version to Android, which still asks each time. Without it Android may ask for this first |

The car runs apps as user 10; the app writes the number of the user it runs as. What is missing is listed on the page of the backdrop (while
the deck cannot float), in the diagnostics, in the first run and in the settings, tab Permissões, where a card's "How to allow" leads. Only the first two keep
the deck from floating (`Permissions.missing`). The system is asked for the first once a second and off the main thread, because it may take
long to answer; a loss is acted on as soon as the answer is there.
The fine location is asked for because the car may have no source of a position but its GPS.

### When the deck must get out of the way

Safety rule, above every feature. All windows of ours are hidden at once, and stay hidden until it is over, when:
- the gear is R, or the reversing/surround camera is on. That camera is not drawn by Android, so no window or front app shows it:
  its state comes from the VDBus domain `rvc` ("The camera", below);
- a phone projection (CarPlay `com.desaysv.vehicle.carplayapp`, Android Auto `com.google.android.projection.sink`) is full screen;
- a system screen or any app the deck did not place is full screen in front.

The list of windows comes from a cache in the app's process that only accessibility events empty, and not every change of a window sends
one, so an old list could keep the deck hidden or over another app. The deck empties the cache itself by setting the service's info
again while it is open: with every look (half a second) for 3 s after an event, otherwise every 2 s. Windows without a size are left out.

Once running, if the deck cannot tell, it hides: gear unknown, screen unknown (an empty window list, or none for 3 s), or `rvc` connected
and silent. One exception: while the deck itself is moving apps, and for 5 s after its last move, Android may tell nothing of the windows.
Then what was seen last still counts, for 4 s at most (`LastSeen`): hiding would cut the move off and start it over. It only keeps a deck
that is on the screen there; it never brings one back. The gear, the camera, a page of ours, a missing permission, and another app or a
projection that is seen hide it at once as ever.

The rule is the pure function `hideReason`; its inputs are read on every change and four times a second. A crash must leave the
car's own interface usable: no window outlives the process.

**The eye.** Android does not list an app window that touchable ones cover completely, so the deck would never see what comes in front.
One pixel of the margin beside the centre (`DeckFrame.eye`) is therefore open in every scene: no card, gap, sheet or zoomed app covers it.

**The camera.** `rvc` has two signals, `VIDEO_SIGNAL` (786635) and `RVC_STATUS` (786634), both subscribed. As a safety net they are also
read, **one after the other**, on connecting and then every 10 s. The pure class `CameraState` keeps them (not yet seen on the car):

| What `rvc` says | The deck |
|---|---|
| Status 2 in either signal | Hidden |
| Status 1 in both | Shown |
| Any other status: no value. It never changes a known value, and it is an answer, not silence | As the last real value says; with none yet, only the gear counts and the diagnostics say "the camera has not reported yet" |
| Connected, and a signal has not answered for 25 s | Hidden, except in P, or a car that never answers could not show the deck at all |
| Not connected | Only the gear counts, and the diagnostics say so |
| Disconnected while the camera was on | Hidden until that signal gives a real value again, or the gear is in P |

A push always wins over a read that was asked for before it. The car's service keeps no value: each read asks the camera's unit again, up
to five times with a second between, and holds **one lock** all that time. A write needs the same lock, and the car's own 360 button is a
write: reads in a hurry would make the driver's button wait. Pushes do not take it. So: never read more often, never both at once, and
silence is 25 s, above 10 s plus two reads of 5 s. A read that gets no value answers **100**, and it can at any time, not only
before the first value. Pushes are only ever 1 or 2. Never write to `rvc`:
`AVM_ICON_PRESS` opens the camera. The diagnostics log how long the reads take.

### Coming back

Known limit: after a **force-stop** nothing of the deck runs, not even at the next start of the car, until the user opens it; Android
also takes its accessibility service off the list, and the deck puts it back only with the `WRITE_SECURE_SETTINGS` grant. It tries
three times, then waits for the user, and never writes the list when it could not read it.

The car's Home button starts the stock launcher and then sends the permission-free broadcast
`com.desaysv.systemui.ACTION_CLICK_HOME_MENU_KEY`; the deck answers by showing the current layout (setting, on by default). It also starts
with the car (setting, on by default). "Leave CarDeck" in the settings closes it until it is opened again or the car starts.

"Disable CarDeck" closes it and keeps `enabled = false`: the start of the car does not open it, no trip is recorded, and the accessibility
service goes off where the deck may switch it on again by itself (`WRITE_SECURE_SETTINGS`). The app's icon then opens a page whose only
button enables it. The notification listener stays bound by Android, unused.

**After its process is killed** the deck comes back by itself, the layout as in the configuration, without the page or the app of the
centre. The service keeps in its own small file whether the deck is open, whether it had the screen (an app that the user put in front
gives no), and which apps it has put there since it was opened, with those that did not take their place. The system starts the service
again with no intent, or Android restores the backdrop first; both do the same, and the second one nothing. The pure
`Past.comeBack` decides:
- the user had closed it: nothing;
- an app of the user was in front: open, but behind it;
- otherwise in front, as soon as the gear, the camera, a phone projection and the accessibility service allow, like any other time that
  the deck comes up. If the user has meanwhile opened another app over the whole screen, or a small window is on top that is
  neither of an app the deck had put there nor of an app card, or a page of ours is open, it stays behind (`mayCover`). That includes a
  sign-in or a permission prompt over one of the deck's apps: it cannot be told from a dialog of the user's;
- the fourth time within ten minutes: it stays closed until the user opens it, because the drawing itself may be what kills it.

While the deck is open and its accessibility service is not there, the service of the deck asks for it again, up to the three times above.
When another app was in front, Android may drop the service instead of starting it again; the accessibility service comes back all the
same, and the app then starts the deck's service itself. What was kept counts only until the car starts again (Android's count of starts):
after that, the setting above decides. Coming back sends nothing to the car.

### The cluster

The instrument cluster is a second Android display (2, else another of 1920x720; never any other) that the car draws inside its own panel, in
an oval, and only in its navigation view. `ClusterControl` asks the car for that view and gives it back (`ClusterNavigation` of carbus),
opens the map's own cluster window there and lays the widgets over it (`ClusterOverlay`). The decisions are the pure `ClusterState.on`.
The requests and their order are those of QuickSettings; CarDeck's own use of them is not yet seen on the car.

- **Only a tap asks for the view.** Asked again while it is up the cluster leaves it, and the car does not tell which view is on. So it is
  asked for once; when it may be up already (another app is there, one took the cluster before, Google Maps has opened its own window, or the
  same source is tapped again) the car's own panel is asked for first and the view half a second later: the two in a row are not yet seen on
  the car. "Back to the car's own panel" is always sent. A view changed with the wheel or by the car cannot be noticed: the page says so and
  offers to show it again.
- **A failure of the deck's own view gives the car's panel back**: the display, the map's or the widgets' window is gone, the map did not open
  in 15 s, the car or Android refused. That request is repeated every 2 s until it goes out, and until then no other choice is taken. It is
  not sent when another app has come by then, or when one that was behind the deck's window shows again. A second choice that cannot be shown
  (not installed, not open) leaves the first one there, and widgets that Android refuses leave the map.
- A request has 2 s. One that hangs cannot be stopped: nothing else is asked until it ends, then the car's panel is.
- **After a kill** what was there, and which other apps were, is kept in a small file, and nothing is sent or drawn before a look. An app that
  came meanwhile keeps the cluster. Still the deck's: the widgets are drawn again and the car is asked nothing. Otherwise, after a new start of
  the car, or after the third kill without a tap between, the panel is given back.
- **Only builds with a cluster window** (the patched Waze and Google Maps), and only while the app is open on the centre screen, or that
  window closes itself. Google Maps' is never closed by the deck: opened again during a route it would not show the route.
- **Any app may take the cluster.** Each app that uses it decides for itself, and the deck asks nothing of the others. Every 2 s it looks at
  the windows of that display (`dumpsys window`, which needs the DUMP permission). Another app that is new there, or that has come to the
  front, has taken the cluster: the deck removes its widgets, asks the car nothing, does not come back by itself, and the page names the app
  and offers to show it again. A tap is carried out also when another app is there; the deck closes no window but Waze's. If that app stays in
  front for 15 s, the page says so and the cluster is left as it is.
  When another app takes the cluster, the strip says it once, and the rail's Cluster button has a dot until its page is opened.
- **What the deck asked for does not stay up empty.** Google Maps' window, for one, never talks to the car. So after stepping aside the deck
  goes on looking, and when no other app has had a window there for more than 3 s it asks for the car's own panel, once. Any visible window
  counts, also widgets alone: QuickSettings shows them there without a map while they are being placed. While its setting
  "Widgets on the cluster" is on they stay there, so the view is not given back by itself then: only the page's button does it. A kill of
  CarDeck while it waits ends that watch too.
- **Windows that cannot be read are not an empty cluster**: a tap then sends nothing, and what the deck has there stays, marked as not seen.
  A map that was still opening is given back, and so is the cluster when CarDeck is left. Leaving gives nothing back once another app has come.
- Not noticed: an app that asks the car for the cluster without a window of its own there, or that shows the same map window as the deck, and
  windows of the car's own software that belong to no activity or known phone projection.
- **Known with QuickSettings**: it believes that the view is not up when it sends its first app there over the deck's, and its request then
  ends the view: the car's own panel shows. Bring the app back and send it again. And if QuickSettings had put Waze there, going from Waze to
  another source in CarDeck closes that window, and QuickSettings gives the view back: "Show again" mends it.
- "Widgets only" has a black ground, because Google Maps may have opened its window there by itself.

### App windows

`WindowEngine` places one app at a time and checks its real bounds (accessibility windows) after each step, with a time limit. What each
step should be is chosen by the pure `Arrangement`. Not yet seen on the car; the emulator column of "What was tried" says what it did.

1. The app has no task: its explicit MAIN/LAUNCHER component, no package set, with launch bounds plus the bundle keys
   `android.activity.windowingMode=5` and `android.activity.forceFreeformWindowingMode=true`, flags `NEW_TASK | LAUNCH_ADJACENT` (as the
   stock launcher does).
2. The app has a task, full screen or freeform: `ActivityManager.moveTaskToFront` with the same bundle. It is the only public call that
   gives a freeform window new bounds. The id of another app's task is only in the system's own report (`dumpsys activity activities`),
   which the app reads with the two recommended permissions; without them step 1 is all there is.
3. Still in the wrong place: once more, the other way. Then, if it covers no other app's cell, it stays where it is and the frame goes
   around its real bounds. **If it would cover another cell, or fills the screen, it is not shown**: the backdrop goes in front, the
   others are raised again, and its card says so and offers to open it in the centre.

A move by the task is given 6 s before the other way is tried, because it is only late when the system is busy, and a second request places
the app twice. While nothing is known of the windows no step is chosen: an app that cannot be seen then is not gone.

While one app goes to the whole centre, one card of ours over it says that it is opening, with the header on it, until the app is in place.
The last line stays open, so that it is noticed when it comes.

When all are in place each app is moved once more, one line of pixels shorter and back: Android can leave an app that was moved without the
inset of its title bar, and asking for the same bounds again changes nothing. An app that the deck had to start gets that again 3 and
10 seconds later, because its real screen may come after its first one. A move also brings the app to the front, so it is done only while
the app is still seen in its place with nothing over it (`isInPlace`): one that the user has sent away stays away.

An app whose only task is on another display, the instrument cluster, is neither opened nor moved: that would take it from there. Its
card says so (known only with the two recommended permissions).

A screen of another package that comes up inside an app's cell (a sign-in, a permission prompt) counts as that app's. A full-screen one
hides the deck, which returns when it closes. An app of the layout whose step was cut short by a page counts as
placed wherever its window is, unless it may be over the whole screen. When steps are cut short (another layout, the camera), the app may still come up late: the
backdrop covers it (`Leftovers`, at most five times in a row), but never an app that the deck did not open. The same for an app that was
given up for taking too long. The apps are asked again only when their places
changed or the deck was hidden. A scene belongs to one grid: when the screen turns it is built again,
and the deck comes to the front to place the apps, which Android has moved with the screen (only if it was showing until then).

A zoomed card, or an app opened in the centre, is the same call with that one app; returning asks for the layout again.

| What was tried | Android 11 emulator (stock, without the car's patches) |
|---|---|
| Freeform windows that do not overlap, and taps on each and on the panes | All stay visible |
| A tap on a full-screen task behind a freeform window | It comes in front and the window is gone; the panes prevent it |
| A new launch intent, with any flags or `windowingMode=1`, for a task already freeform | Ignored: old place, old mode |
| `moveTaskToFront` with bounds | Moves it in about a quarter of a second; also a full-screen task |
| Duplicate tasks after all of it | None: one for each app |
| Title bar of a freeform window | About 57 px at the top of the app, with maximize and close buttons. None on the Android 15 emulator |

**The header.** Every app card has a header of ours: one opaque, touchable pane across the window, as high as Android's title bar and at
least 76 px, with the top corners of a card. It shows the app's icon and name on the driver's side and an arrow at the other end, and all
of it opens the switcher. From that tap on the header's window reaches to the foot of the centre: the
switcher's own takes no touch before it is first drawn, and the app would get it.
It is there while the app opens, plays only audio or is closed. It lies over the title bar, so that nobody can
maximize, drag or close the window there: a touch that starts on the header never reaches the window. The header ends
where the bar ends, so that the app's own first line is not cut, and what it needs above that is taken from the window
(`DeckFrame.window`); without a bar the window starts where the header ends. Android 11 draws its bar over the app and only tells the
app how high it is: one that does not heed that (seen on the emulator with an old action bar) can still have its first line behind the
header.

**How high the title bar is** depends on the system, so it is measured and not assumed (`TitleBar`). Up to Android 13 every app draws the
bar itself; from 14 on that is off, in 15 it is gone, and whether the system draws one is up to the maker of the car. Before the first
app comes the deck opens `ProbeActivity`, a transparent window of its own that takes no touch, in that app's place for half a second, and
reads how far below the top of the window the content begins. The value is kept with the build of the system and the density, and measured
again when either is another. Until then, or when it fails (the window did not come within 3 seconds or came up elsewhere; the next five
starts then do without it, because it holds back the first app, and the one after them tries again):
42 dp up to Android 13, none from 14 on. The diagnostics show the value and let the user choose "with" or "without"; the open windows then
move by themselves. Not yet seen on the car.

Two small untouchable panes give the bottom of the window the corners of a card, in the
wallpaper's look.

**An app that leaves its place** by any other way (enlarged, dragged) hides the deck, as any app in front does. When nothing but the
deck's own apps hid it, the deck puts them back by itself (`Strays`): once, and not again within a minute, so that it never fights the
user or an app that insists. It then stays hidden until the car's Home button. It never does so with another app, the camera or a projection in front, or
for an app that the deck itself opened over the whole screen.

**An app that takes too long** to open gets a card that says so, with a line left open so that its window can be noticed under it. When it
comes to its place after all, the card goes and the app is one of the deck's again (`withLate`).

**An app that is gone** from its place for a second, closed or crashed, leaves a card that says so (`Lost`). After Back the layout
returns instead, when the app had the whole centre, after a fifth of a second. The apps under it may show again when it closes: they are never taken for its screens.

A pane over a whole app window (audio only, "is closed") leaves the window's last line of pixels open: Android stops listing a window
that is covered completely, and the deck would take the app for gone.

Never leave a duplicate task. An activity of ours that takes focus (permission prompt, settings intent) raises our task over the
apps: run it in its own task and restore the layout's windows afterwards.

### Diagnostics

A page that stays in the app (`shell/lab`), for the owner to run in the car by hand: each test shows something, measures what it can and
asks what the eyes see; the gear and the camera are logged with times. Results are on the page and in a text file in the app's external
files folder. The test of the car's bars comes first and starts between them, so that the answers can be seen. If the deck may not show
(gear, camera), the test ends without an answer and the page says why; the page itself never opens over the camera or a projection.
It also lists every value read from the car with its raw number, to hold against the car's display. It writes nothing to the car. In the
mock build it also flips the simulated gear and camera, "no value" included, moves the simulated car (speed, ignition, no value at
all) and tries every control against it.

A debug build also has tools for the rounds on the emulator (`src/debug`, by adb only): the simulated car, the deck's state and single places
of the gallery. With the file `files/real-feeds` it uses the real notifications, messages, voice and trips beside the simulated car. The
build of a release fails if they are in it.

## Packages (`com.carlosrpg.cardeck`)

| Package | Owns | Depends on |
|---|---|---|
| `model` | Pure Kotlin: grid, cards, layouts, presets, rail, configuration, validation, JSON | nothing |
| `theme` | Six skins x dark/light, gauges, wallpapers, shared Compose controls | `model` |
| `window` | `WindowEngine` (app windows), `PaneHost` (overlays), geometry, accessibility service, visibility rules | `model` |
| `apps` | Installed apps, icons, running list, launching | `model`, `window` |
| `car` | `CarRepository` (climate, energy, assist, speed, tyres...), its gates, the simulated car | carbus |
| `media`, `nav`, `weather`, `trip`, `messages`, `notifications`, `cluster` | One feed each, as `StateFlow` | `car` where needed |
| `cards` | One composable per card type; reads feeds, draws with `theme` | all feeds |
| `shell` | Deck service, controller (single source of UI state), bars, pages, sheets | everything |
| `update` | Looks for a newer published version, downloads and checks it, and installs it after a tap | `car`, `theme` |
| `settings`, `editor` | The settings pages and the layout editor | `model`, `theme`, `shell` |

One `DeckController` holds the UI state (`StateFlow<DeckState>`) and takes intents; its reducer (`DeckState.on`) is pure and unit tested.
The user's configuration is part of that state and has no other copy: the panes, the pages and the backdrop follow a change at once
(`DeckEvent.Configure`), and it is saved by itself, off the main thread.
Wiring is by hand in `DeckApp` (no DI library). Feeds are started only while something shows them, except the trip recorder; the
updater looks while the deck can be seen.

## Model

- Grid: portrait 6 columns x 12 rows, landscape 12 x 6. A card is a rectangle of whole cells.
- `Layout` = id, name, cards for portrait and for landscape. Both must be valid on their own, and each is edited on its own. An
  orientation the user has not drawn (a new layout) is arranged from the other one; the editor says which cards found no space there.
- Cards: built-in types (below), or an **app card**: a name plus one or more apps in order. Its header opens a
  strip to switch the app drawn there, among those that are installed; size and place never change. The choice is remembered. An app has
  one window: when two app cards of a layout come to the same app, the first in reading order keeps it and the other shows its next app, or
  an empty state. In the other card's strip that app is shown as unavailable.
- Favourites: apps in the user's order; none chosen, the card shows the first installed ones.
- Presets: Duo, Mini, Navegar, Coluna, Painel, Cinema, exactly as in the prototype.
- **Driver side.** Cards with buttons sit on the driver's side, map and video on the other. Presets are written for a driver on
  the left; the setting "driver on the right" mirrors columns and moves the rail. Every layout, the user's too, is stored as for a
  driver on the left; `DeckConfig.cards` gives the cards as shown.
- **The rail can be hidden** (`showRail`, on at first), for more space: the cards and the app windows take its width. A button at the
  driver's end of the status strip hides and shows it, as does a switch in the settings. While it is hidden a button in the dock opens
  it over the cards as a sheet for a moment, with all eight buttons. The eye stays where it is, and no hide rule depends on the rail.
- **Restoring the presets** puts the three first layouts back in the dock and the two first app cards as they were; the user's own stay.
  An app card can be deleted only when no layout has it, and the two first ones never.
- Three active layouts, changed with the dock's arrows. After them come the apps that are open outside the layouts, the
  newest five; an arrow with nothing more on its side is off. A spoken "next layout" goes around the layouts only. Any number of saved layouts. The user can edit, create, duplicate,
  rename and delete their own; editing a preset saves a copy.
- Rail: Apps, Abertos, the five that the user picks, Ajustes. Defaults: Cluster, Arquivos,
  Android Auto, CarPlay, Mensagens. Others offered: drive/battery mode, regeneration, auto hold, recirculation, A/C, voice,
  notifications, trips, Início, Voltar, any installed app. There is no cameras button. The buttons of Mensagens and Avisos carry the number of what is new, as
  does the bell in the status strip.
- A button for a mode of the car (drive, battery, regeneration) opens its values side by side in a sheet: none cycles.
- Stored as versioned JSON; an unreadable or invalid file falls back to defaults and keeps the bad file beside it (`.bad`),
  after a second try to read it; the status strip says so. A file read only in part is said with its own
  text, and so is a change that could not be saved. A file that only lacks newer fields leaves no `.bad`.
  Only what is broken falls back: one bad layout does not cost the others.

## The layout editor

- `editor/Editor.kt` is pure and is part of `DeckState`: the drafts of both orientations, what undo goes back to, the open panel. Nothing
  of it is in the configuration, or in the file, until it is saved. So the camera, reverse gear and a hidden deck only pause it, and a kill
  loses only the draft. A finger that the system takes away puts the card back; so does turning the screen.
- It opens from the settings (any of the three places, a new layout for one, or any of the user's own layouts, which is then saved without
  a change to the dock and goes back to the list) or with a finger held for 0.8 s on a card or on the header
  of an app's card. Never while the car moves: both only say why. An editor that is open when the car starts to move stays. The rest of
  the touch that held a card presses nothing.
- It is one opaque sheet with the real cards, dimmed and without touch; an app is an icon, and its window stays where it is until the
  layout is saved. The bar of the editor takes the dock's place, with the main buttons at the driver's end.
- Move by dragging, resize by the corner, change places by dropping on another card. The colour of the landing place says what letting go
  will do: free, swap, does not fit (`LayoutDraft.drop`).
- Each orientation is edited on its own, also the one that the screen does not have, drawn smaller. In a new layout the other one follows
  the one being drawn until it is touched.
- A layout with no card in an orientation cannot be saved. Whatever shows something else (the car's Home, the arrows, a page, an app) asks first
  when there are changes: save, discard or go on; and then does what was asked. The warning about video waits: no video is seen under it.
- An app card is created and changed here and in the settings in one form (`DeckState.form`), and is saved at once: it is the same card in
  every layout. The form asks before it drops changes or deletes the card.

## Behaviour

- **First run**: look, layout and driver's side, permissions, the notice about video. Each choice is made at once. Skipping or finishing
  sets `welcomed`; its close button and the car's Home only put it off until the next start. The settings open it again. Back goes one step back, and
  closes it on the first one.
- **Settings**: tabs in `DeckState.detail`, side by side, so Back closes the page, after a form or a question (`DeckState.ask`) over it. A
  changed form, or a new name of a layout, asks first. In portrait the tabs are over the page, in landscape at the driver's side.
  They open on the tab that was open last while the deck runs (`DeckController`). A question before something is lost (`Sure`) always
  highlights the answer that loses nothing.
- **Ways back**: the rail has no Início and no Voltar unless the user puts them there, so nothing may need them. Every page has its close or
  back button in its head, at the driver's end (`SheetFrame`, `LocalDriver`); an app over the centre and a zoomed card have "back to the
  layout" in the header at the same end, and the editor "cancel" in its bar, with the save at the other end. The dock's arrows and the
  layout's name also bring the layout back. A test in `DeckStateTest` goes through all of them. By voice: "voltar" and "início".
- **Android's own Back** goes to the window with the focus. Over the cards nothing of the deck has it, so the app in use gets it. A page, a
  sheet, the editor and a question take the focus and are closed by it as by Voltar (`PaneHost`), or it would act unseen on the app below.
  A Back that the deck sends right after one of them closed waits until the app has the focus (`focusReturnsIn`), and is dropped when the
  deck has been hidden or covered meanwhile.
  The car's gesture, a swipe from the edge of the screen, was not yet seen with the deck.
- **Voltar** (a button that the user may put on the rail, or by voice): closes the topmost of: warning or sheet, editor (asks when there are changes), page (first from a conversation or a trip to its list). With none open it sends Android's
  Back to the app in use (accessibility service); an app in the centre area that has nothing to go back to closes and the layout returns.
- **Início** (the same, and the car's Home button): closes everything and shows the active layout. **Apps**: every installed app with search, whose text
  and place in the list are kept for the next time; one opens over the whole
  centre area with the bars still visible. **Abertos**: the three active layouts and the running apps.
  Known limit: an app that closed by itself is opened again when a page is opened and closed.
- **Dock**: layout arrows, temperature, fan (same control), volume. Hidden while a keyboard is up.
- **Closing an app** (Abertos): the deck stops showing it and asks Android to end it (`killBackgroundProcesses`). An ordinary app can do
  no more: one that plays or navigates in the background goes on, and the page says so. A closed app stays closed until it is asked for.
- An app that cannot be resized, and a phone projection, opens over the whole screen: the deck hides, and is back on its layout after it.
- **Android Auto / CarPlay**: the projection app; when it cannot be opened, the page of the car's settings that connects a phone
  (not yet seen on the car).
- **Volume**: `AudioManager.adjustVolume`, as the wheel's buttons; the car shows its own bar.
- **Tela cheia** in an app card's switcher enlarges the card to the centre area, and back; meanwhile the dock names the card ("App
  windows").
- **Cluster** button: page to choose what the instrument cluster shows: the car's own view, Waze, Google Maps, widgets only; and
  widgets over the map on/off. The widgets are QuickSettings' own 13, drawing for drawing and with its colours in every skin
  (`ClusterWidgetViews`), and so is their editor: each has its own place and size (`ClusterLayout`: the centre as a part of the cluster,
  and a scale of .5 to 2, for one and for all), is dragged from its tile to the picture, moved in it, taken out by dragging it off, and
  pulled by a corner, only at a stop; the cluster follows the finger before anything is saved. A tap on a tile puts a widget in the first
  free spot, or takes it off. The six places of 0.1.2 and before are read as such positions; its speed widget is gone. A tap on a source switches the cluster
  ("The cluster"); after a start of the app the choice is only shown, with a button for it.
- **What people wrote** (messages, and notifications with `message`) is hidden while the car moves, by the same rule as for video: the
  driver sees who and how many, and can listen. The user can allow it on the messages' page, at a stop (`messagesInMotion`, off at first).
  In QuickSettings hiding is a plain setting, whether the car moves or not.
- **Answering**: a quick reply or a dictated text first shows as a draft; only a tap on "send" sends it. One answer at a time, and leaving
  the conversation drops it unless it is on its way.
- **Trips**: "clear" deletes the deck's own list, and "delete" one trip of it, after a question; neither touches the car's Trip B,
  which the page only shows. A total over trips of which some do not say has a "≥".
- **Voice**: a sheet at the foot of the screen, with one button that stays in its place through all the states.
- **Video in motion**: an app marked as video, shown in a card or in the centre area while speed > 0, brings a warning: audio only
  (a pane covers the video), or continue; "do not show again, at my own risk" starts unticked and can be undone in the settings. Unknown
  speed counts as moving: a stop is only proven by 0 on the car's display or by the gear in P, so standing in D counts as moving. The
  answer lasts until the car stops, or until "show the video" on the cover asks again (it shows it at once when the question is off).
  The mark belongs to the app, not to the card (YouTube and Netflix at first; the user can mark others).
  An app that opens over the whole screen while the car moves asks the same first, with "do not open" for an answer: its picture cannot be
  covered there. **While the deck is hidden it cannot warn or cover anything**: a video that was put over the whole screen at a stop plays
  on when the car moves.
- A page rises for a moment when it opens (160 ms) and goes at once. Nothing else moves by itself.
- Theme: six skins; dark, light or automatic (the car's day/night).

## Cards

Every card type of QuickSettings, with the same data and the same safety gates, plus a few of our own:

| Card | From QuickSettings | Notes |
|---|---|---|
| Media, Climate, Car mode (battery mode, regeneration, hold target), Autonomy, Navigation (next turn), Assist, Weather, Trips | yes | Port logic and its tests |
| Notifications, Messages, Tyres, Consumption (last 50 km) | shown there outside its cards | |
| Clock, Favourites, App card | new | |

Sizes adapt: each card declares the sizes it supports and has a compact form for its smallest. A card is one function of `cards`, drawn by
the room it gets and not by its name for a size; the gallery of the diagnostics page shows every size, with a car of its own.
- What a card needs from the deck is `CardActions`. Assist, Climate and Car mode answer in the place that was touched
  (`Answers`); the dock and the rail answer in the status strip (`DeckService.tell`).
- A tap on the dock's temperature opens a sheet with Turn on and Turn off for the climate; it shows the state read back. A tap on the
  speaker mutes. For a driver on the right the whole dock is mirrored.
- A value the car did not give is a dash, and its scale is empty: never a 0. Digits have one width.
- Buttons, and the first of two or more values side by side, are at the driver's end.
- Climate: the fan is the same control as the temperature. The passenger's has its place while the zones are apart and there is room.
- Car mode: the values of each mode side by side. The drive mode is only in the larger sizes, because the car then shows its own picker.
  The hold target can be set only when the last reading of the car itself, not an asked value, is Forced (`canHold`).
- Media: one cell high it is a strip, with buttons as high as the strip and the progress along its lower edge. A tap beside the buttons
  opens the app that plays. What has no length (radio, live) shows no progress.
- Navigation: only what the map app says; a part it leaves out is left out, not guessed. A tap opens the app; without a route the card offers
  the user's map apps. Lanes and a button to stop the route, which QuickSettings has, are left out.
- Weather: the pictures of the sky are drawn once and rendered in six ways (`WeatherArt`). The clock card shows the weather under the time.
- Notifications: the whole card is one button, to the page. Messages: a tap on a conversation opens it, and the button at the driver's end
  reads it aloud. Trips: the trip under way or the last one, or that there is none yet.
- Alerts, messages, trips and voice are invented in the emulator build and the gallery (`SampleFeeds.kt`). In the car `ready` false says that
  Android's list, or the file of the trips, has not been read yet.

### Feeds

- **Media** (`MediaRepository`): the media sessions of the apps, and the car's own sources (Bluetooth, USB, CarPlay, Android Auto, radio)
  through `CarMedia`, polled every 2 s and only while no app plays. The one that plays has the card, an app before the car; when none does,
  the one already on it stays, also after a restart (`chosenSession`, `CarPlace`). The car takes it from an app that does not play when its
  source changes to another, because the radio never says that it plays. No answer from the car is not a change: it may be a read that failed.
  An app that only loads has the card after one that plays, and the car is asked meanwhile. A command goes out only from a tap, to the car
  one at a time. A car read that hangs, or an app's cover, is waited for, never repeated. Covers are decoded off the main thread at up to 512 px, again only when they change.
- **Notifications** (`DeckNotificationListener`): the one listener of the app. It keeps nothing and passes each call on to the feeds, so a new
  feed is one more line in it. Its class name is in the adb command: renaming it takes the access away.
- **Navigation** (`NavFeed`, pure rules in `Route.kt`): a notification of the navigation category, or an ongoing one of a known map app.
  The apps change the order of their texts, so each piece is known by its form (time, duration, distance), in English and Portuguese. The
  turn comes from the patched Waze's own data, else the app's arrow as a one-colour shape, else the words.
- **Weather** (`WeatherRepository`): Open-Meteo, no key. Only the position rounded to two decimals leaves the car, with no identifier, and
  only while a card shows the weather: every 30 min; after a failure at 15 s, 30 s, 1, 2, 4 and then every 5 min. The place name comes from
  Android's geocoder, for the same rounded position. The last answer is kept in the app's files and shown for up to 6 h.
- **Trips** (`TripRecorder`; pure rules in `TripTracker`): the one feed that runs without being shown, for as long as the process does. It
  only reads: 10 or 11 items every 2 s with the ignition on, else 4 items every 10 s, one look at a time in the repository's queue
  (`CarRepository.look`). It holds nothing awake. A trip begins with the ignition, or with a car that moves whatever
  the ignition says, and ends where the car was parked for 10 minutes; a silence as long ends it at the last look. Distance is the counter
  of the ignition cycle, else the odometer, else speed over time; a counter that falls or jumps counts only when the next reading agrees.
  Known limit: after ten minutes without a look in mid-drive (the app dead, the car's service mute) a new trip begins, and the km between
  are in neither, because nobody saw how long they took. A clock put forward by ten minutes in the first kilometre counts up to that
  kilometre twice. Electricity is the battery's charge times 18.3 kWh, without what a plug put in; fuel is the car's counter. What was not
  read over all of the trip but a kilometre or 5 % is unknown. The cost is fixed when the trip ends, and needs a price for all that was used
  (settings, tab Carro; always in reais). The trip under way is on the disk every 30 s, so a kill goes on with the same trip; the last 2000
  trips are in `trips.json`, a file that cannot be read is kept as `.bad`. Trips have no place names: finding them
  would send exact positions to a service.
- **The way of a trip** (`TripRoute`, `TripMap`), as in QuickSettings: while the car is driven the recorder asks the GPS for a position every
  2 s (`Positions`), keeps one every 15 m that is accurate to 50 m, and notes with it whether the engine ran. At most 2000 points, thinned
  where the road is straight, never where the engine went on or off. Each ended trip has its file in `routes/`, deleted with the trip. The
  page of a trip draws it over OpenStreetMap's tiles, green on electricity and amber on the engine; they are fetched only for the trip that
  is open, which tells that server the area, and stay in the app's cache. Without the fine location there is no map.
- **Notifications and messages** (`AlertsFeed`): Android's own list, less what is not news (running services, the route, the player, downloads
  under way, what its app marked as minimal, a group's summary beside its members). Every 30 s the list is compared with Android's and a link
  that is down is asked for again. A conversation exists only while its notification does: WhatsApp Automotive takes it back when its owner's
  phone leaves the car, so nothing is kept, written down or logged. Reading aloud marks as read only here; the app is told by "mark as read".
- **Answers**: a conversation is its notification and who is in it, so an answer is dropped when an app shows another person under the same
  notification. To WhatsApp Automotive directly, which says whether it went out, but only when the conversation's account is the only one
  open; in any doubt, and to any other app, through the answer button of its notification, which belongs to one account and only says that
  the app has it. When it cannot be known whether it went out, its words stay on the page of the conversation until the driver closes them
  (`MessagesState.unsure`), and no "try again" is offered. One that did not go out waits there too. When another page is open by then, or
  none, a line says it, and that line waits for the deck to be seen.
- **The owner's other apps** (`OwnApp`): asked only when signed with the same key, over a link that does not end the deck when they die.
- **Voice** (`Ear`, `Speaker`): listens through QuickSettings (it knows how to hear on this car), else through the system's recogniser.
  QuickSettings may send the sound to Google with the key set in it, the recogniser to its maker. Reads with the car's own voice, else
  Android's. When the deck hides, on Cancel and in a call, reading and listening stop at once. **An older QuickSettings, without `stop` in
  its `VoiceProvider`, cannot be stopped**: it keeps its microphone until the sentence ends, and may still send it to Google; the deck drops
  what comes back. Sound already on its way to Google cannot be called back in either. What is missing to listen, or went wrong, stays on
  the sheet. The Voice button opens an app, a page or a layout, in Portuguese or English; never a control of the car.
- The simulated media, route and weather are made only where `DeckApp.mock` is, or inside the gallery, which has actions of its own.

QuickSettings (`../QuickSettings`, same owner, read-only for this project) is the reference implementation for car, media,
navigation, weather, trips, notifications, messages and cluster. Port what is needed, cut what is not; keep its comments about
the car's quirks. Both apps can be installed together: never clear Trip B, never bind port 8080, never depend on the other app running.

## Car rules

- Reads and writes go through jconfig-carbus (`app/libs`). **Nothing writes to the car on its own**: every write starts from a tap or a
  released slider. Keep QuickSettings' gates (ignition on, emergency braking below 10 km/h, second tap to turn a safety function off).
- `CarInfoProxy.init()` on the main thread. A wrong id reads 0, so use the nullable reads. No subscribe: poll (2 s while shown).
- Climate writes use the "set" items, one step for each command, and the close-panel watch, as QuickSettings does.
- Regeneration needs no interlock.
- One bus connection for the process (`DeckApp`). The gear and the camera are read by `CarSignals`, for the rule that hides the deck;
  everything else by `CarRepository`, which shows the gear from there and reads it itself only at a tap whose gate needs it. The
  repository makes its own calls one at a time; the reads of `CarSignals` are not in that queue.
- **Reading.** A card or bar collects `car.watch(groups)` with its lifecycle, and only those groups are polled. Panes have a lifecycle of
  their own, stopped while the deck is hidden (`PaneHost`), so nothing is read then. Null is "the car gave no value": a failed read, a
  car not connected, no answer for 12 s. Where 0 is a real value (regeneration, recirculation, drive mode) an item the car never sent
  cannot be told from it.
- **Writing.** Each control is one function of `CarRepository`. It asks a pure gate (`Gates.kt`) and answers `Allowed`,
  `Confirm` (tap again) or `Refused` with a reason to show. Before the write the car is read again, and the gate must pass on that
  reading itself, not only on an asked value laid over it. A stepper answers the tap from the last poll, adds up taps, and then reads
  again: if its gate refuses by then (the zones were joined, the value is gone) the move is dropped.
  The asked value shows until the car says the same, or for 4 s. A write that could not go out within 5 s of its tap is dropped, never
  sent later.
- **Second tap.** What counts as one is decided in `car` (`SecondTap`), not by a card: the same control, at least 0.6 s after the question
  so that a double tap does not confirm, and at most 5 s after it (`CONFIRM_MS`). A card only shows "tap again" for that time.
- **Below 10 km/h** must be proven: by item 119, the speed on the display, or by the gear in P read at the tap. Item 0 reads 0 on the
  move, so it can only refuse. Item 119 has no reading at a stop: standing in D is refused as well, and the driver is told to use P.
  The GPS speed (`GpsSpeed`) can only refuse too, here and in the video rule: it is never shown and never proves that the car is slow. It takes
  the positions other apps ask for (passive provider), up to 5 s old and 30 m wrong; below 5 km/h it counts as nothing.
- Drive mode, which QuickSettings does not have, is gated as in the stock settings: ignition on, and in EV+ no way
  out of Eco. Snow, mud, sand and off-road are not offered, but Eco, Normal and Sport can be chosen from them, as on the stock page.
  Which modes this car has is not known; only Eco was seen. The windscreen defrost's item is not yet seen on the car.
- A change of drive mode, from anywhere, makes the car's settings app show its own full-screen picker over everything, the deck included,
  until 5 s without a touch (not yet seen on the car: the owner should look for it). So no button that cycles the modes.
- Tyre pressures were seen right on the car in QuickSettings; the warning per wheel is not yet seen on the car. No trip meter is ever
  written.

## Look and size

Everything on screen is made of the controls in `theme` (`DeckTheme.colors`, `.style`, `Controls.kt`, `Gauge.kt`, `Text.kt`, `DeckIcon`),
in the prototype's units: 1 dp is one unit, 900 across the short side. The diagnostics page has a gallery of all of them in any skin.
- A window has a transparent background, and a card may be translucent: the wallpaper behind is the backdrop's. The strip, the dock, the
  rail and the edges of an app's card draw their own part of it (`OnWallpaper`), because the car's bars or an app's window are behind them.
  The wallpaper is one picture for the skin, the palette and the size of the screen, drawn once off the main thread and shared by all of
  them (`Wallpaper.kt`). The last two sizes are kept, for the screen held so and turned.
- The gaps and the areas of built-in cards draw their part of the wallpaper too, to cover the shadow that Android puts around an app's window.
- What is wrong is in `DeckColors.warning`, red in every skin: the accents are violet or green in some.
- No blur (Android 11 has none for us) and no shadows. The dark Aurora and Horizon cards are therefore denser than in the prototype.
- `ContrastTest` keeps every text at 4.5:1 or better on what can be behind it. A new colour or surface goes in it.
- Disabled is faded; a value the car does not give is null, shown as a dash, and takes no touch. A slider reports only its release,
  and not a vertical swipe; the caller then shows the asked value until the car answers.
- A rail button makes a long name narrower or smaller, never cut. With eight buttons they are 121 units high on a portrait screen and 84 on a landscape one.

Touch targets at least 76 px at 1440x1920; when in doubt, larger. English and Brazilian Portuguese (`values`, `values-pt-rBR`);
no hard-coded text. No binary fonts for now: system families only.

## Build and releases

`-Pdeck.mock=true` (default) simulates the car for the emulator; `-Pdeck.mock=false` for the head unit.

CI builds and tests every pull request and merge with a key made for that run and no secret. After a merge to `main` (or by hand, there
only), the job `version` picks the next patch; if nothing but `docs/`, `design/`, `scripts/`, `.github/` or Markdown changed since the last
release, there is no new version and only the site is updated. The job `release` signs the APK for the car with the repository's key and
checks its version, that the car is not simulated, and its certificate against the one written in the workflow; the job `publish`, which
never sees the key, makes the GitHub release with checksum, `version.json` and the Windows kit; the job `pages` puts `docs/` on the site
with the APK and `version.json` taken from that release. Runs on `main` go one after the other, and each can be done again after a failure.

**Updates** (`Updater`): while the deck can be seen, once a day (an hour after a failure), it reads `latest/version.json` from the site.
With "Update automatically" (on by default) a higher version is downloaded without a word, also on the move; one that fails is tried
again an hour later, a file that was wrong a day later. When the file is ready and the car is at a proven stop (`isMoving`), the deck
offers it in a sheet, never over a page, another sheet or a warning, and once for each version, day and start of the car, however that
offer ended. Without the setting only Settings, About offers it, and a tap downloads it after reading once more what is published. A
tap goes to Android's own question, which is never answered for the user; a proven stop is asked for before the download that a tap
begins and always before the install. The file must have the published size and SHA-256, this app's id and version, and the signature
of the installed app, looked at again at the tap. Files of other versions are deleted. After the update the deck opens again if it was
open, and says so once. Not yet seen on the car. The simulated build never looks. Android 12's install without a question is not used:
with `targetSdk` 30 it would work on Android 12 and 13 only, and the car has 11.

Android's question is a dialog of another package, so the visibility rule alone could take it for a screen of the app below, or never see it
under a page of ours. The deck therefore hides when it asks for it, for up to 5 s until it comes and then while it is in the window list
(`Question`), and is back when it is answered. Not yet seen on the car.

**The site** loads nothing from elsewhere: `docs/adb.js` is our own small ADB client over WebUSB. The commands it runs are read from the
permission list written on the page; `PublishedCommandsTest` compares both pages, the kit and the README with `Permissions`.
`docs/site.test.mjs` also checks every link, that both languages have the same parts, and that each name in bold
in the guides (`guide.html`) is written word for word in the app's strings: a text changed in the app fails it until the guide follows.
