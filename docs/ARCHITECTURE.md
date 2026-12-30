# CarDeck architecture

A customisable launcher deck for the Jaecoo J7 head unit (Android Automotive 11, API 30, portrait 1440x1920, sideloaded,
no root, no system signature). It also runs in landscape. The approved design is the prototype in `design/`
(`design/renders/*.png` to look at, `design/project/` for exact layouts, colours and icons). The prototype's behaviour is
the specification unless this file says otherwise.

What is marked **unverified** was read in the firmware or in Android's sources, and never seen on the car. Say so in code
comments, PRs and docs; an emulator pass is not proof for the car.

## The screen

Nothing here is the system HOME app: the car does not allow replacing it. The deck is a set of windows:

| Layer (bottom to top) | What | Rules |
|---|---|---|
| Backdrop | `BackdropActivity`: full screen, draws the wallpaper | **Never receives a touch.** A tap on a full-screen task brings it in front of every freeform window |
| App windows | Real apps (Waze, YouTube...) in freeform windows, placed exactly over their cell | **Two app windows of a layout never overlap.** Only an app opened in the centre area covers the others, on purpose |
| Panes | Our overlays: status strip, left rail, bottom dock, one per built-in card, one frame per app card, full pages | **Every pixel that is not an app window belongs to a touchable pane**, gaps included |
| Sheets | App switcher strip, editor, warning dialog | Above the panes |

An overlay swallows touches even where it is transparent, so an app's area is a real hole: no window of ours there except
small ones (the app card's chip) and untouchable decoration (rounded corners).

Panes are `TYPE_ACCESSIBILITY_OVERLAY` when our accessibility service is on (they can then cover the car's own bars) and
`TYPE_APPLICATION_OVERLAY` inside the usable area otherwise. Both cases must work.

### When the deck must get out of the way

Safety rule, above every feature. All windows of ours are hidden at once, and stay hidden until it is over, when:
- the gear is R, or the car shows its reversing/surround camera, or the gear cannot be read while the camera app is in front;
- a phone projection (CarPlay `com.desaysv.vehicle.carplayapp`, Android Auto `com.google.android.projection.sink`) is full screen;
- a system screen or any app the deck did not place is full screen in front.

If the deck cannot tell, it hides. A crash must leave the car's own interface usable: no window outlives the process.

### Coming back

The car's Home button starts the stock launcher and then sends the permission-free broadcast
`com.desaysv.systemui.ACTION_CLICK_HOME_MENU_KEY`; the deck answers by showing itself (setting, on by default).
"Leave CarDeck" in the settings closes it until it is opened again.

### App windows

`ActivityOptions` with launch bounds plus the bundle keys `android.activity.windowingMode=5` and
`android.activity.forceFreeformWindowingMode=true`, flags `NEW_TASK | LAUNCH_ADJACENT` (the stock launcher's own
`FreeformHelper` does this). **Unverified:** moving a task that is already freeform may be ignored by the car's patch;
`WindowEngine` therefore checks the real bounds (accessibility windows) after a launch and falls back step by step,
reporting what worked in the diagnostics page.

## Packages (`com.carlosrpg.cardeck`)

| Package | Owns | Depends on |
|---|---|---|
| `model` | Pure Kotlin: grid, cards, layouts, presets, rail, configuration, validation, JSON | nothing |
| `theme` | Six skins x dark/light, gauges, wallpapers, shared Compose controls | `model` |
| `window` | `WindowEngine` (app windows), `PaneHost` (overlays), geometry, accessibility service, visibility rules | `model` |
| `apps` | Installed apps, icons, running list, launching | `model`, `window` |
| `car` | `CarRepository` (climate, energy, assist, speed, gear, tyres...), mock and CarInfo sources | carbus |
| `media`, `nav`, `weather`, `trip`, `messages`, `notifications`, `cluster` | One feed each, as `StateFlow` | `car` where needed |
| `cards` | One composable per card type; reads feeds, draws with `theme` | all feeds |
| `shell` | Deck service, controller (single source of UI state), bars, pages, sheets | everything |
| `settings`, `editor` | The settings pages and the layout editor | `model`, `theme`, `shell` |

One `DeckController` holds the UI state (`StateFlow<DeckState>`) and takes intents; its reducer is pure and unit tested.
Wiring is by hand in `DeckApp` (no DI library). Feeds are started only while something shows them.

## Model

- Grid: portrait 6 columns x 12 rows, landscape 12 x 6. A card is a rectangle of whole cells.
- `Layout` = id, name, cards for portrait and for landscape. Both must be valid on their own, and each is edited on its own. An
  orientation the user has not drawn (a new layout) is arranged from the other one.
- Cards: built-in types (below), or an **app card**: a name plus one or more apps in order. With more than one app, its chip
  opens a strip to switch the app drawn there; size and place never change. The choice is remembered.
- Presets: Duo, Mini, Navegar, Coluna, Painel, Cinema, exactly as in the prototype.
- **Driver side.** Cards with buttons sit on the driver's side, map and video on the other. Presets are written for a driver on
  the left; the setting "driver on the right" mirrors columns and moves the rail. Every layout, the user's too, is stored as for a driver on
  the left; `DeckConfig.cards` gives the cards as shown.
- Three active layouts, changed with the dock's arrows. Any number of saved layouts. The user can edit, create, duplicate,
  rename and delete their own; editing a preset saves a copy.
- Rail: five fixed buttons (Início, Voltar, Apps, Abertos, Ajustes) and five the user picks. Defaults: Cluster, Arquivos,
  Android Auto, CarPlay, Mensagens. Others offered: drive/battery mode, regeneration, auto hold, recirculation, A/C, voice,
  notifications, any installed app.
- Stored as versioned JSON; an unreadable or invalid file falls back to defaults and keeps the bad file beside it (`.bad`).
  Only what is broken falls back: one bad layout does not cost the others.

## Behaviour

- **Voltar**: closes the topmost of: warning or sheet, editor (asks when there are changes), page. With none open it sends Android's
  Back to the app in use (accessibility service); an app in the centre area that has nothing to go back to closes and the layout returns.
- **Início**: closes everything and shows the active layout. **Apps**: every installed app with search; one opens over the whole
  centre area with the bars still visible. **Abertos**: the three active layouts and the running apps.
- **Dock**: layout arrows, temperature, fan (same control), volume.
- **Cluster** button: page to choose what the instrument cluster shows: the car's own view, Waze, Google Maps, widgets only; and
  widgets over the map on/off.
- **Video in motion**: a card or centre app marked as video while speed > 0 shows a warning: audio only (a pane covers the video),
  or continue; "do not show again, at my own risk" starts unticked and can be undone in the settings. Unknown speed counts as moving.
- Theme: six skins; dark, light or automatic (the car's day/night).

## Cards

Every card type of QuickSettings, with the same data and the same safety gates, plus a few of our own:

| Card | From QuickSettings | Notes |
|---|---|---|
| Media, Climate, Car mode (battery mode, regeneration, hold target), Autonomy, Navigation (next turn), Assist, Weather, Trips | yes | Port logic and its tests |
| Notifications, Messages, Tyres, Consumption (last 50 km) | shown there outside its cards | |
| Clock, Favourites, App card | new | |

Sizes adapt: each card declares the sizes it supports and has a compact form for its smallest.

QuickSettings (`../QuickSettings`, same owner, read-only for this project) is the reference implementation for car, media,
navigation, weather, trips, notifications, messages and cluster. Port what is needed, cut what is not; keep its comments about
the car's quirks. Both apps can be installed together: never clear Trip B, never bind port 8080, never depend on the other app running.

## Car rules

- Reads and writes go through jconfig-carbus (`app/libs`). **Nothing writes to the car on its own**: every write starts from a tap or a
  released slider. Keep QuickSettings' gates (ignition on, emergency braking below 10 km/h, second tap to turn a safety function off).
- `CarInfoProxy.init()` on the main thread. A wrong id reads 0, so use the nullable reads. No subscribe: poll (2 s while shown).
- Climate writes use the "set" items and the close-panel watch, as QuickSettings does.
- Regeneration needs no interlock.

## Look and size

Touch targets at least 76 px at 1440x1920; when in doubt, larger. English and Brazilian Portuguese (`values`, `values-pt-rBR`);
no hard-coded text. No binary fonts for now: system families only.

## Build and releases

`-Pdeck.mock=true` (default) simulates the car for the emulator; `-Pdeck.mock=false` for the head unit. CI builds both APKs, the release
one unsigned. Signing for the car uses the owner's key from their own `local.properties`.
