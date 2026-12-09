<div align="center">

# DumbyLuba

**Drive your Mammotion robot mower from your phone, locally, with your own mowing planner.**

Validated on the LUBA 2 AWD · other Mammotion mowers connect in read-only mode, [testers wanted](docs/features/supported-models.md)

> **This repository is a fork** of [cleborgne-pro/DumbyLuba](https://github.com/cleborgne-pro/DumbyLuba), the original
> project. Fixes made here are offered back upstream as pull requests. For official releases, issues and documentation,
> use the [upstream repository](https://github.com/cleborgne-pro/DumbyLuba).

[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0--only-blue.svg)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![ESP32](https://img.shields.io/badge/ESP32-PlatformIO-E7352C?logo=espressif&logoColor=white)
![Status: experimental](https://img.shields.io/badge/status-experimental-orange.svg)
![Unofficial](https://img.shields.io/badge/Mammotion-unofficial-lightgrey.svg)

[Features](#features) ·
[Installation](#installation) ·
[Quick start](#quick-start) ·
[Documentation](docs/FEATURES.md) ·
[Contributing](CONTRIBUTING.md)

<br>

<p align="center">
  <img src="docs/images/home.png" width="190" alt="Home">
  <img src="docs/images/map.png" width="190" alt="Garden map">
  <img src="docs/images/route-preview.png" width="190" alt="Route preview">
  <img src="docs/images/heatmap-wifi.png" width="190" alt="Wi-Fi heatmap">
</p>

</div>

DumbyLuba is a free and open-source Android app (Kotlin, Jetpack Compose) that talks directly to **Mammotion robot
mowers** over Bluetooth Low Energy. The **LUBA 2 AWD** is the only model validated so far; the other Mammotion mowers
(LUBA 1, LUBA 3, LUBA mini, Yuka…) are recognized and connect in **read-only mode** (telemetry, map, diagnostics, no
motion and no blades) until each one is adapted and tested with its owners: see the
[supported models](docs/features/supported-models.md). It reads the robot's map, **computes the mowing route on the phone**, checks it against the
robot's footprint, simulates it, then has the robot follow it command by command, with return to base, recharging and
resume. Above all, it adds what the official app does not offer:
[remote control with the camera view](#remote-control-with-the-camera-view), fast and animated route generation,
full simulation, Wi-Fi / mobile / RTK coverage maps, a mowing area painted with your finger, a last position that is
truly remembered, a photo of the obstacle after a contact, and plenty of debug tools.

The repository also contains the gateway that sits on the robot (Android phone or ESP32), a printable enclosure
charged by contacts at the base, and a small home server.

The app UI is available in English and French: it follows the phone language, or the language chosen in Me → Language.

> [!IMPORTANT]
> **Before you start**
>
> - **A device placed on the LUBA is required to control it over Bluetooth.** The robot's Bluetooth only reaches a
>   few meters: an old Android phone or an ESP32 board placed on the robot holds the Bluetooth link, and your phone
>   drives it over Wi-Fi anywhere in the garden ([gateway](docs/features/gateway.md)). Direct Bluetooth from your
>   phone is only useful right next to the robot, for tests and setup.
> - **The ultrasonic sensors are not available**: the known protocol does not publish any ultrasonic distance.
>   Only the **bumper** detects obstacles; the app reacts on contact (stop, back-off, bypass), not on approach.

> *DumbyLuba is an experimental, open-source Android app that drives Mammotion robot mowers (validated on the
> LUBA 2 AWD, other models in read-only mode) over Bluetooth LE with on-phone coverage path planning, simulation, obstacle bypass, interrupted-mow resume, signal
> heatmaps and an on-robot Wi-Fi gateway (Android phone or ESP32). Unofficial, not affiliated with Mammotion,
> provided without any warranty.*

> [!WARNING]
> **Unofficial, experimental project, with no warranty whatsoever.** This software is not affiliated with,
> endorsed by or supported by Mammotion. It sends motion and blade commands to a dangerous machine, using a
> reverse-engineered protocol that may change with any firmware update.
>
> - Start with the blades stopped, the robot in sight, no children, animals or people in the area, and STOP within
>   reach.
> - That the robot's firmware stops it when the app goes silent **has not been demonstrated**: check it on your own
>   robot (Service → Command cutoff) before any mowing.
> - Using it may breach Mammotion's terms of use and affect the robot's warranty.
> - Only the LUBA 2 AWD (`Luba-VS…`, X series `Luba-VP…`) receives motion and blade commands. Any other model stays in read-only mode: do
>   not try to bypass it, report your model instead ([supported models](docs/features/supported-models.md)).
> - "Mammotion", "LUBA" and "Yuka" are trademarks of Mammotion, named only to indicate compatibility; the name
>   DumbyLuba does not imply any endorsement.
>
> You use it entirely at your own risk (see sections 15 and 16 of the [license](LICENSE)).

## Contents

- [Added in this fork](#added-in-this-fork)
- [What the official app does not do](#what-the-official-app-does-not-do)
- [Coming next](#coming-next)
- [Screenshots](#screenshots)
- [All features](#features)
- [How it works](#how-it-works)
- [Supported hardware](#supported-hardware)
- [Installation](#installation)
- [Quick start](#quick-start)
- [Development and tests](#development-and-tests)
- [Repository layout](#repository-layout)
- [Documentation](#documentation)
- [Project status](#project-status)
- [Data and privacy](#data-and-privacy)
- [FAQ](#faq)
- [Contributing](#contributing)
- [License and acknowledgements](#license-and-acknowledgements)

## Added in this fork

Features in this fork that the [original repository](https://github.com/cleborgne-pro/DumbyLuba) (1.19.0) does not
have, as of 1.39.12. Bug fixes are not listed here: see the [CHANGELOG](CHANGELOG.md) from 1.19.1 on.

**Robot models**
- **Yuka mini (`Yuka-MN…`) with full control**: routes, mowing and joystick, not read-only.
  - No cutting height anywhere in the app, since the deck height is set with a knob on the robot. A single pass is
    planned, and the blades start without waiting for a height report.
  - Wider tracking limits for its rear-wheel drive and front casters: 15 cm when leaving the dock (LUBA 2: 10 cm) and
    45 cm on the route (LUBA 2: 30 cm).
  - Shown as a Yuka mini: its own illustration on the home screen and Robot page, and a top view with rear drive
    wheels and front casters on the maps.
  - Planned for its own 19 cm cutting width (LUBA 2: 40 cm): the route preview's coverage and unmowed area, the
    simulation and the border loops use it.
  - Pass spacing of 12 cm by default (LUBA 2: 25 cm), the same overlap in proportion to the deck. A spacing above
    13 cm, such as a LUBA's 25 cm, would leave unmowed strips and is brought back to 12 cm; a narrower one you chose is
    kept.

**Planning**
- **Sweep route mode**, next to Zamboni and Spiral, for mowers that tear the lawn when they pivot:
  - Passes in racetrack order, so every U-turn rolls; the outer loops driven as one spiral; the orientation chosen by
    the number of pivots, shown in the route summary.
  - The links between runs are rolling curves checked against the chassis; a pivot on the spot is the last resort.
  - Up to 10 perimeter loops (were 4).
  - Resumes, recoveries, obstacle bypasses and missed bits are joined by rolling curves too, approximate start points
    being preferred to pivots.
- **Seek weeds** route mode, for sparse weeds on gravel: a quick scout with 2.5 m between passes while the gateway's
  camera maps the plants sticking up, then a short cut over each weed the scout did not already drive over, up to 3
  rounds, then home. Blades on throughout.
- **Turns on a forward arc** while mowing (the robot drives forward and turns at once) instead of pivoting on the spot,
  which skids on slopes. No room ahead, or near the base: a pivot as before.
- **Gentle line keeping**: a drift off a straight pass is taken back at no more than 15°/s, and a steady sideways slip
  on a slope is met by holding the heading a few degrees uphill, instead of weaving back and forth over the line.
- **Transit inside the zones being mowed mows**: a link that stays entirely inside them keeps the blades running.
- **Adjacent zones planned as one area**: passes run across the shared edge instead of turning at the common border.
- **Rolling U-turns: maximum cost** (setting): how much longer a rolling U-turn may be than a pivot before the planner
  falls back to pivots.
- **Part of the route**: mow only from x % to y % of the prepared route. The robot goes there blades off, mows that
  part, then returns to base. The preview, the Route preview page and the live map during the mowing grey out the
  parts left out, with start and stop markers.
- **Task settings remembered per area**: selecting a zone, or a set of zones, brings back the mode, spacing, direction,
  borders, U-turns, speed and height last used there. The recharge thresholds stay shared.
- **Turn clearance in front of obstacles** (setting, 1.2 m by default): rows end short of a mapped obstacle, so the
  robot never turns on the spot facing it up close.
- **"Mow this route"** in the simulation dialog, to send a simulated route straight to the robot.
- **Outer margin** can be set with no border loop.

**Mowing that carries on by itself**
- **Passing faults resume by themselves**: after a camera image loss, a link cut or a GATT timeout, the mowing waits for
  the link to settle and the robot to stand still, then resumes from the saved progress (up to 3 tries in 3 minutes,
  and 5 resumes in a row without 2 m of mowing). Their stop notification and the mowing report are held meanwhile and
  dropped once the mowing runs again; they are only posted if the resume gives up.
- **Camera stops pause instead of ending the mowing**: an object the camera places on the ground is bypassed like a
  contact, a person or animal is waited for 10 s, then the route resumes from where the robot stands. A lost camera
  image pauses for 5 s, then 10, 20 and 30 s if it keeps coming back, and only gives up after 8 in a row without 2 m of
  progress.
- **Driven back into its area**: a start or resume with the robot beyond its zones first drives it, blades off, 40 cm
  inside; with the chassis sticking out of the zone, it backs into the safe surface along its trail; nose to the edge
  with no room to turn, it reverses straight to the nearest spot where it can turn (up to 2 m). The same straight
  back-off is used when a recovery during the mowing finds no room to turn. A back-off that leaves the chassis up to
  30 cm over the edge still resumes, instead of failing as outside the area.
- **A resume the current map refuses** (the map was corrected since the mowing started) says so, and how to restart the
  same zones from the progress reached with "Part of the route".
- **Pause button** on the mowing bar: the robot and blades stop, and the link and progress are kept.
- **Resume after a lift** (optional):
  - Once the robot is level, still and unlocked on its buttons (within 30 minutes), the mowing resumes, and the lifted
    spot is left until the end of the mowing.
  - This also covers a robot that locks itself just after a stop.
  - It never applies after you have pressed STOP or pause.
  - Lifts dated before the start are ignored.
- **A turn the robot refuses (-2804) near an obstacle** no longer ends the mowing. The robot backs off a settable
  distance, then restarts gently.
- **Recovery after drifting off the route** never backs the robot towards a mapped obstacle. It also keeps steering away
  until the robot is clear of the obstacle's reserve.
- **Resumes by itself** after the gateway's Bluetooth queue saturates, or after a Wi-Fi cut while a route is being sent.
- **A late robot position is waited for**: with the blades off, the robot is stopped and up to 12 s are given for a
  fresh report before the drive gives up (pilot and gateway tracking alike). Blades turning keep the strict limits.
- **A spin on the spot the robot ignores** is asked again after 3 s, twice, before the turn is given up.
- **Blades up to speed before moving**: each cutting stretch waits until the blades are confirmed spinning. On the map,
  the trail is drawn differently where the blades were off (transits).
- **Low-battery return follows the robot**: the gateway re-checks the return reserve as the robot moves, instead of once
  per leg. The drive back is priced at the blades-off drain (a quarter of the mowing drain), so far from the base the
  robot no longer turns back well above the low threshold.
- **No stop at zone borders on the way**: the safety check of the chassis ahead follows the planned route through a
  bend or a narrow neck between zones, instead of only projecting it straight ahead.

**Charging station**
- **Recharge uses the official Mammotion return** from wherever the robot is, as the Mammotion app does. The local route
  to the base takes over only if the robot refuses or does not start it.
- **Docking retried** after "Recharge has failed" (-1203), up to 3 times while the robot is in front of the base.
- **Leaving the dock copes with a loose dock**: the first metre only stops on a gross swing, and after that the corridor
  follows the line actually taken.
- **The exit line is learned** from the robot's own exits, or set by driving it straight off the dock with the
  joystick, and kept across map changes.
- **"Charging station moved"** (self-check 29) is named as such, with what to do, and only once it lasts more than
  90 s: the robot reports it for about a minute after every docking.
- **"Set the station here"** in the Charging station dialog, with the mower docked and charging, instead of setting
  the station again in the Mammotion app.
- **Leaving the dock while charging**: if the robot, still charging, ignores the pilot's exit commands, the gateway
  falls back on the firmware's own leave-dock, then the route carries on from where the robot stopped.

**Map and sync with the Mammotion app**
- **Delete a zone, no-go zone or passage from the robot**, with a confirmation that names what lies inside it. The robot
  map is read again to check the deletion.
- **Phone-only zones can be renamed**; the new name is given to the robot when the zone is synced.
- **Map sync made reliable on real gardens**:
  - A new zone starts recording outside the existing zones (the firmware refuses it otherwise, -1122), and a zone made
    smaller is replaced by deleting the old one first, only when the sync listed that deletion.
  - Zones keep their overlap with their neighbours; narrow parts are kept in the synced outline; outlines bend round the
    charging station; a zone recorded by driving is retraced where it was driven.
  - The recording starts on a straight stretch, the join onto the outline avoids short sharp pivots, and an outline
    survives a Bluetooth stall.
  - Every zone is driven exactly along its points by default, because a zone's edge is the path the mower took while
    its boundary was driven or its points were placed on it. A switch on each zone ("Edge placed with the mower: drive
    it exactly") turns it back to the older trace, half a chassis plus 15 cm inside the edge; the phone remembers the
    zones switched off. An exact outline still bends round the charging station and the saved obstacles, the rest
    staying on the points.
  - Mower-placed outlines keep their corners; only a corner the robot cannot turn on is curved, inside the zone.
  - The sync map follows the robot while it drives and can be pinch-zoomed, and the sync page shows the live front
    camera.
  - **Retries before giving up**: a refused turn (-2804), a robot that does not move, or a lost camera image is tried
    again; then the outline is started elsewhere; and when the robot ignores the gateway's drives, the gateway's
    Bluetooth link to it is restarted once.
  - A robot already inside the zone being synced stays inside it on the way to the start (no shortcuts over raised
    edges).
  - **Pause / Resume** on the sync page, and a "Drive the mower" joystick deck under the sync map.
  - **Plants over the edge: drive through them** (switch per zone, off by default): while that zone is recorded the
    camera stops only for people, animals and vehicles, and obstacles it saved earlier for plants or furniture are
    left out of that zone's outline.
  - Starts down to 20 % battery (was 40 %).
  - An outline recording left running in the robot (after a lost link) is cancelled by itself, instead of blocking the
    joystick with "Robot not ready".
  - **Off the outline: back along it and carry on.** When the robot leaves the safe area beside an outline it is
    recording, it reverses along it (along its own track if it drifted, on gravel for instance) and goes on, up to 3
    times per outline. A lost gateway link is waited for, and a long outline gets time to finish (its time limit
    scales with its length, up to an hour).
  - **Points placed with the mower are kept** after a zone is synced, as the base of edits and later syncs; routes,
    drives and simulations still plan on the robot's own outlines.
- **Drive the mower while correcting the map**: the map correction editor shows the mower live (a dot with a line for
  its heading). A "Drive the mower" button opens a compact joystick deck (same supervision tick and stop rules as the
  Manual control page), and a boundary point dragged within a fingertip of the mower lands exactly on its position:
  drive a few metres, drop the next point on the mower, and so on.
- **Record by driving**: holding the joystick straight back retraces the path and erases it, as in the Mammotion app; a
  tap hides a note over the map.
- **Follow the mower while mowing** (map setting): the map zooms to about 12 m around the mower when a mowing starts.
- **Map panels are full pages**, and back returns to them from the pages they open.

**Gateway**
- **Camera obstacle watch**: during the pilot's automatic drives (routes, drives to a point, map sync) the gateway phone
  takes the robot's front camera stream through the Mammotion account signed in on it, and runs an on-device object
  detector (EfficientDet-Lite0 on LiteRT) a few times a second:
  - A person, animal, vehicle or furniture close ahead, seen in 2 of 3 frames, stops the robot; so does the image
    being lost while driving. The frame that stopped it is kept on the gateway.
  - A drive waits for the camera stream to settle before moving (its start disturbed the robot's Bluetooth).
  - An object beside the route ahead does not stop the robot; nor, while a map sync records an outline, does a fixture
    lying outside that outline. People and animals stop it wherever they are.
  - **Camera calibration** (Camera page): four marks on the ground tapped in the live view set where detections lie.
  - Never used for the joysticks or the firmware's own mowing; a switch on the gateway screen turns it off.
  - The gateway's log says what the watch saw on each drive (frames analysed, stops, best score of each kind of
    object, weak ones included), so a miss can be told apart from a watch that was not running.
- **Black screen when idle** on the gateway phone: after a minute without a touch the whole screen turns black at
  minimum brightness, so it does not light up the garden at night; a touch brings it back. The camera watch keeps
  working underneath.
- **No direct Bluetooth from the pilot unless you ask for it**: an unreachable gateway is retried, and Service →
  Connection has a "Connect over direct Bluetooth" button.
- **The gateway stays reachable** after a Wi-Fi access point switch and on Android 17.
- **Gateway battery current** ("81 % +0.39A") on the gateway and on the pilot.
- **Flat-ground reference** accepts a gateway phone mounted at any tilt.
- **The gateway stamps the robot's commands with the pilot's clock**: a gateway phone with no SIM drifts, and the robot
  dropped every command more than about a second behind the pilot's time (-2804 "control delayed").
- **Slow Bluetooth link**: while frames are waiting to be written, keepalives and error queries wait so the latest move
  goes first, as the joystick does.
- **Cart model** (watch only): a second detector trained on the robot's own frames logs what it takes for the
  cart during drives, to measure it before anything steers on it.
- **The gateway keeps its own Wi-Fi log**, with the access point it is on and each roam between access points, and
  records what the robot received at the start of each tracking.

**Headlamp**
- **Headlamp button** on the map and on the Manual control page; it also works while the gateway mows and needs no
  Mammotion account.
- **Full brightness**: the manual switch alone leaves the Yuka mini's lights dim, so switching the lamp on with the
  robot idle starts the official return and cancels it at once (about a second), which brings the lights to full
  brightness.
- **On automatically for drives in the dark**: when the sun is less than 2° above the horizon at the robot's position,
  or when the camera image gets too dark (a cloudy evening). The app never switches it off; docking does.

**Controls and alerts**
- **Mow while driving** on the Manual control page: the blades start when the box is ticked and stay on until it is
  unticked (or STOP, a guard, leaving the page, 30 s without joystick input), the joysticks only driving the wheels;
  under supervision, down to 15 % battery.
- **Washing spot**: save where the robot is hosed down, then send it there by itself, blades stopped.
- **Front gate stops**: "Front gate (inside)" and "Outside the gate" are saved the same way (Manual control → Front
  gate). The robot drives there blades stopped, and on arrival the phone notifies you to open the gate, with sound
  every time, even outside mowing. Shown as amber markers on the map. A mowing, return or resume going through the gate
  stops at the stop on its side and waits for "Gate open" (notification button or a prompt over any screen).
- **"I am supervising the robot" lasts 5 minutes** after the last joystick input, shared by every manual control screen.
- **On-screen STOP keeps the link**, so the robot can be resumed at once.
- **Joystick down to 5 % battery** (was 30 %), to drive the robot home by hand.
- **Smooth joystick on a slow gateway link**: the joystick's command always goes next, and the robot's background
  reads are spaced out while writes are slow, so the robot no longer surges and stops. A gap in the writes is no
  longer taken for "wheels commanded without progress", and a lift the robot logged before the drive (already cleared
  on the robot) no longer stops it.
- **Outage notifications** can be turned off, and clear themselves on reconnection. RTK loss notifications are a
  separate setting, off by default.

## What the official app does not do

| | Highlight | In one sentence |
|---|---|---|
| 🎮 | [Remote control + camera view](#remote-control-with-the-camera-view) | drive the robot with joysticks from indoors while watching its camera |
| ⚡ | [Fast, animated route generation](#fast-animated-route-generation) | your route, computed on the phone and drawn before your eyes in the actual mowing order |
| 🎬 | [Simulation](#full-simulation) | the whole mowing session replayed at high speed, recharges included, before the robot sets off |
| 📶 | [Signal coverage map](#coverage-map-wi-fi-mobile-rtk-bluetooth-gnss) | Wi-Fi, mobile, RTK, Bluetooth and GNSS heatmaps of the garden, plus terrain |
| 🧪 | [Plenty of debug tools](#plenty-of-debug-tools) | blades, camera, navigation, border, zones, Bluetooth, telemetry… |
| ✏️ | [Map corrected on the phone](docs/features/map.md#correcting-the-map-local-corrections) | adjust zones and no-go zones, add no-go zones and obstacles, without touching the Mammotion map; each correction can be undone on its own |
| 🕹️ | [Zones recorded by driving, beyond the Mammotion map](docs/features/map.md#mammotion-zones-and-dumbyluba-zones) | drive the robot around a new zone, passage or no-go zone like in the Mammotion app; kept on the phone, mowed and travelled like the others, surface beyond the Mammotion boundaries hatched |
| 🖌️ | [Mowing area painted with your finger](#paint-an-area-to-mow) | paint the area to mow right now, overlaid on the map |
| 📍 | [Last position remembered](#a-last-position-that-is-truly-remembered) | find the robot even when it is offline, with its track and timestamp |
| 🚨 | [Obstacle or stuck alert with photo](#obstacle-or-stuck-alert-with-the-camera-image) | notification and a photo of the obstacle taken by the camera after the back-off |

### Remote control with the camera view

- **Two on-screen joysticks** (forward/backward and turn, usable together), adjustable top speed from 10 to 100%,
  blades always stopped.
- **From indoors**: with the [gateway](docs/features/gateway.md) placed on the robot, commands go over Wi-Fi; no more
  Bluetooth range limit, as long as Wi-Fi covers the garden.
- **Camera view**: the robot's video (front/left or right camera) is shown as a thumbnail over the app while you
  drive; you can move and resize it with your finger ([camera](docs/features/camera.md); a Mammotion account is
  required for video).
- **Safe by design**: releasing the joysticks sends STOP; if your phone goes silent for more than 2 s, the gateway
  stops the robot itself.

<p align="center">
  <img src="docs/images/manual-control.png" width="200" alt="Manual control">
  <img src="docs/images/gateway-pilot.png" width="200" alt="Control through the gateway">
</p>

[Manual control](docs/features/manual-control.md) · [Camera](docs/features/camera.md)

### Fast, animated route generation

- **Your route, not a black box**: zone order, mode (Zigzag, Optimized, Checkerboard, Zamboni and Spiral experimental), direction of the passes
  (automatic, changed every session, or one manual angle for the whole task, chosen on a map of the zones), pass spacing, number of border
  laps, inset, height, decreasing-height passes for tall grass (up to 3 passes, for example 70 → 55 → 40 mm), speed,
  recharge thresholds, working hours.
- **Computed on the phone**, no cloud: orientations evaluated in parallel, continuous mowing (a started cell is
  finished before the next one), start from the point nearest the robot or from a point picked on the preview
  (can be saved per zone), safe links, chassis checked on every translation and every pivot.
- **Animated**: the preview draws itself progressively, pass after pass, **in the actual mowing order**, with the start
  point, border laps, coverage, unmowed area, distance, duration and number of recharges.

<p align="center">
  <img src="docs/images/zones.png" width="180" alt="Zones in mowing order">
  <img src="docs/images/task-settings.png" width="180" alt="Task settings">
  <img src="docs/images/animated-trace.png" width="180" alt="Route drawn progressively">
  <img src="docs/images/route-preview.png" width="180" alt="Checked preview">
</p>

[Preparing a mowing session](docs/features/mowing-preparation.md)

### Full simulation

- The prepared route is replayed on the map, **from ×1 to ×300**: slow, straight exit from the base like the robot,
  start, mowing, returns to base, recharges, resumes at the exact interruption point, final return.
- Adjustable scenario: mowing already done, starting battery, battery life, recharge duration.
- Exactly the same route the robot will follow: you can then **run it with the blades stopped** to check it on the
  ground, then mow.
- Obstacle simulation: place an object on the map and watch the robot hit it, back off and bypass it.

<p align="center">
  <img src="docs/images/simulation.png" width="200" alt="Simulation scenario">
  <img src="docs/images/mowing-in-progress.png" width="200" alt="Mowing in progress">
  <img src="docs/images/obstacle-simulation.png" width="200" alt="Obstacle simulation">
</p>

[Simulation](docs/features/simulation.md) · [Obstacle simulation](docs/features/obstacles.md#obstacle-simulation)

### Coverage map (Wi-Fi, mobile, RTK, Bluetooth, GNSS)

- **Automatic** survey during every robot move: the app measures, meter by meter, **Wi-Fi**, **mobile network**,
  **RTK FIX**, **Bluetooth** and **GNSS satellites** (Service → Signal surveys).
- Layers drawn **on top of the map**; optional dedicated run (**Full loop** or **Grid** with a 1 to 10 m spacing,
  blades stopped) to measure everything in one go.
- With a gateway phone on the robot: terrain **slope and relief**, as shading or in a **3D view**.
- **History** of all surveys, viewable on their original map; simulated heatmap to try it out.
- Ideal for placing a Wi-Fi access point, a repeater or the RTK antenna.

<p align="center">
  <img src="docs/images/heatmap-wifi.png" width="180" alt="Wi-Fi heatmap">
  <img src="docs/images/heatmap-mobile.png" width="180" alt="Mobile network heatmap">
  <img src="docs/images/heatmap-rtk.png" width="180" alt="RTK FIX heatmap">
  <img src="docs/images/terrain-3d.png" width="180" alt="3D terrain">
</p>

[Signal surveys and terrain](docs/features/signal-surveys-and-terrain.md)

### Plenty of debug tools

| Tool | What it does |
|---|---|
| **Cutting height** and **Blade test** | apply a height, spin the discs while a button is held, cutting test while moving |
| **Camera** | front/left and right streams, token refresh, forced video activation, detailed player status |
| **Navigation** | short route computed around the robot, measurement of deviation and stopping delay, calibration |
| **Border** | follow a single border at a chosen inset (0 to 100 cm), validate it with its deviation (validated borders in green, borders still to validate in red on the map), then reuse that inset for mowing |
| **Command cutoff** | measure whether *your* robot stops on its own when the app goes silent |
| **Bluetooth and telemetry** | diagnostics campaign, detailed status, latest error among 664 decoded error codes |
| **Sensors and perception** | what the robot publishes about its ultrasonic sensors and camera perception (exploration) |
| **Obstacle tests** | bumper contact, learning an obstacle on contact, bypass, frontal border test (how close a pass end gets to the limit) |
| **Obstacle simulation** | place an object on the map and watch the back-off and bypass, no command sent |

<p align="center">
  <img src="docs/images/service.png" width="180" alt="Service tab">
  <img src="docs/images/blades.png" width="180" alt="Blade test">
  <img src="docs/images/border.png" width="180" alt="Border">
  <img src="docs/images/command-cutoff.png" width="180" alt="Command cutoff">
</p>

All tests are supervised, either hold-to-run or with a permanent STOP button.
[Tests and diagnostics](docs/features/tests-and-diagnostics.md)

### Paint an area to mow

- Map → **Mow** → **Paint a zone**: **paint with your finger**, on the map, the area to mow right now (the damaged
  corner, the strip in front of the terrace…), with a 0.6 to 4 m brush, an eraser and undo.
- Only paint inside existing zones is kept, no-go zones excluded.
- **Next**: the painted area is mowed like whole zones, with the same task settings, route preview, simulation and
  start. To check a route with the blades stopped first, use **Border following** or **Follow, blades stopped** from a
  simulation.
- The robot's map is not modified.

<p align="center">
  <img src="docs/images/painted-zone.png" width="200" alt="Paint a zone">
</p>

[Paint a zone](docs/features/mowing-preparation.md#paint-a-zone) · [Border following](docs/features/tests-and-diagnostics.md#border-following)

### A last position that is truly remembered

- The app keeps, **per robot and on the phone**, the last **reliable RTK FIX** position, its heading, timestamp,
  battery, state and the track of the previous 5 minutes.
- A degraded or stale position never overwrites it; it survives closing the app and restarting the phone.
- Robot offline, battery empty, stuck at the far end of the garden: the map shows where it really was and since when.

<p align="center">
  <img src="docs/images/map-status.png" width="200" alt="Device status">
  <img src="docs/images/map.png" width="200" alt="Map and position">
</p>

[Map: finding an offline robot](docs/features/map.md#finding-an-offline-robot)

### Obstacle or stuck alert, with the camera image

- **Local alerts** produced by the phone, no cloud: robot stuck, lifted, repeated bumper contacts, lost link or RTK,
  critical battery, return impossible…
- **On bumper contact**: stop, back-off along the track, then an **automatic photo of the obstacle** by the robot's
  camera. The photo is shown as a thumbnail in the app and stored with the obstacles (Service → Obstacles); the robot
  then bypasses the obstacle and carries on mowing.
- The robot bypasses the obstacle **as tightly as possible, on the most favorable side** (the inner side near an
  edge). A contact against the **limit of the zone** after a drift is not an obstacle: the robot backs off and resumes
  its line, and a bypass that would cost far more travel than the cut it skips is deferred to the end of the mowing.
- Every contact stays **on the map with its photo** (Obstacles layer); stuck events, wheel slips and lifts form a
  **difficulties heatmap**. An obstacle hit several times is avoided by later mowing sessions, and moves go around
  difficult areas; the obstacle can also be saved.

<p align="center">
  <img src="docs/images/notifications.png" width="200" alt="Local alerts">
  <img src="docs/images/obstacles.png" width="200" alt="Obstacles and photos after contact">
  <img src="docs/images/resume.png" width="200" alt="Resume after interruption">
</p>

[Local alerts](docs/features/notifications.md) · [Obstacles](docs/features/obstacles.md) ·
[Photo after contact](docs/features/camera.md#obstacle-photo-after-a-contact)

### And also

- **Fully local**: the Bluetooth link needs neither an account nor Internet; map, obstacles and logs stay on the
  phone.
- **Resume of an interrupted task** (mowing, blades-stopped run, survey, border following, trial mowing, move to a
  point) after a STOP, a link loss or an app restart, with **Unblock** (back-off to a safe position) and **Resume
  further on** (chosen distance, resume point shown on the map).
- **Safety first**: STOP everywhere, continuous guards, lift detection, supervised tests to measure what *your* robot
  actually does.

## Coming next

- **Editing passages in the local map corrections**: new passages can be recorded by driving
  ([DumbyLuba passages](docs/features/map.md#mammotion-zones-and-dumbyluba-zones)); the passages recorded by the robot
  cannot be edited yet.
- **Varied travel routes to the zones**: the returns to the base already alternate between several approach lanes
  ([return lanes](docs/features/real-mowing.md#return-lanes-to-the-base)); the departures towards the zones still take
  the shortest path.
- Fusion of the robot's rain sensor with the radar and the forecast ([design](docs/RAIN_WEATHER_FUSION.md)); the
  automatic return on confirmed radar rain exists, off by default
  ([rain return](docs/features/rain-and-weather.md#return-to-base-on-confirmed-rain)).
- Autonomous tracking on the ESP32 gateway, and the ESP32-S3 gateway (Olimex ESP32-S3-DevKit-Lipo: firmware 0.5.0
  builds for it) tried on the board.

## Screenshots

Screenshots generated by the app's Robolectric tests, on the test reference map with fictitious data (robot
`Luba-VS-DEMO`, simulated signals); the camera, displayed in a WebView, does not appear.

| Home | Map | Preparation | Preview |
|:---:|:---:|:---:|:---:|
| <img src="docs/images/home.png" width="180" alt="Home"> | <img src="docs/images/map.png" width="180" alt="Map"> | <img src="docs/images/task-settings.png" width="180" alt="Task settings"> | <img src="docs/images/route-preview.png" width="180" alt="Route preview"> |
| **Mowing in progress** | **Resume** | **Charging station** | **Move to point** |
| <img src="docs/images/mowing-in-progress.png" width="180" alt="Mowing in progress"> | <img src="docs/images/resume.png" width="180" alt="Interrupted mowing"> | <img src="docs/images/station.png" width="180" alt="Charging station"> | <img src="docs/images/move-to-point.png" width="180" alt="Move to point"> |
| **Signal survey** | **Terrain shading** | **Map sheet** | **Robot locked** |
| <img src="docs/images/survey-settings.png" width="180" alt="Signal survey"> | <img src="docs/images/terrain-shading.png" width="180" alt="Signals and terrain"> | <img src="docs/images/map-layers.png" width="180" alt="Map sheet"> | <img src="docs/images/robot-locked.png" width="180" alt="Robot locked"> |
| **Gateway on the robot** | **Connection** | **Bluetooth diagnostics** | **Logs** |
| <img src="docs/images/gateway-robot.png" width="180" alt="Gateway on the robot"> | <img src="docs/images/connection.png" width="180" alt="Bluetooth connection"> | <img src="docs/images/diagnostics.png" width="180" alt="Bluetooth diagnostics"> | <img src="docs/images/logs.png" width="180" alt="Logs"> |
| **Rain and weather** | **Mammotion account** | **Me** | **Dark theme** |
| <img src="docs/images/weather.png" width="180" alt="Rain and weather"> | <img src="docs/images/account.png" width="180" alt="Mammotion account"> | <img src="docs/images/me.png" width="180" alt="Me"> | <img src="docs/images/map-dark.png" width="180" alt="Map in dark theme"> |

## Features

| | Feature | In short |
|---|---|---|
| 📱 | [**Interface**](docs/features/interface.md) | Device / Service / Me tabs, global STOP bar, light and dark theme, English or French |
| 🔗 | [**Bluetooth connection**](docs/features/bluetooth-connection.md) | scanning, connection, link loss, link kept in the background, advanced settings |
| 👤 | [**Mammotion account**](docs/features/mammotion-account.md) | optional: map and status through the cloud, camera, native return to base, firmware update |
| 🗺️ | [**Map**](docs/features/map.md) | read over Bluetooth or through the Mammotion account, local cache, zones, no-go zones, passages, base and manual accesses, last known position, map sheet (background, layers, legend), local corrections, border types (open lawn, curb, wall, danger), DumbyLuba zones and passages recorded by driving |
| 🧭 | [**Local planning**](docs/features/mowing-preparation.md) | Zigzag, Optimized, Checkerboard, Zamboni and Spiral (experimental, from the edge or from the centre), Sweep and Seek weeds modes; border laps; decreasing-height passes; continuous mowing; start from the point nearest the robot or a start point saved per zone; chassis checked on every translation and every pivot |
| 🎬 | [**Simulation**](docs/features/simulation.md) | animated route up to ×300 with battery, returns to base, recharges and resumes |
| 🤖 | [**App-driven mowing**](docs/features/real-mowing.md) | route tracking over BLE, cutting height, recharge during mowing, working hours, docking through the official return |
| ⏯️ | [**Resume of an interrupted task**](docs/features/mowing-resume.md) | mowing, blades-stopped run, survey, border, test or move to a point, after a STOP, a link loss or an app restart; Unblock, Resume further on |
| 📋 | [**Task history**](docs/features/mowing-history.md) | latest mowing sessions, surveys and runs (History button on the map); replay of the actual route on the map; route tracking quality (tracked by the pilot or the gateway, deviation from the stripes, position holes); end-of-mowing report, duration and recharges compared with the estimate, estimates adjusted from actual sessions |
| 🪨 | [**Obstacles**](docs/features/obstacles.md) | back-off and bypass after a bumper contact, encountered and presumed obstacles, difficulties heatmap, saved obstacles, obstacle tests, obstacle simulation |
| 🔌 | [**Station and moves**](docs/features/station-and-moves.md) | leave the base, recharge, send the robot to a point |
| 🕹️ | [**Manual control**](docs/features/manual-control.md) | two joysticks with progressive response and haptic notches, blades stopped; record by driving on a dedicated page |
| 🛑 | [**Safety**](docs/features/safety.md) | global STOP, continuous guards, lift detection, decoded error codes, command cutoff test |
| 🔔 | [**Local alerts**](docs/features/notifications.md) | robot stuck or lifted, battery, lost link or RTK, rain |
| 🌧️ | [**Rain and weather**](docs/features/rain-and-weather.md) | RainViewer radar and Open-Meteo forecast around the garden |
| 📷 | [**Robot camera**](docs/features/camera.md) | live video, photo of the obstacle after a contact; obstacle watch on the gateway that stops, bypasses or waits during automatic drives |
| 📶 | [**Signal surveys and terrain**](docs/features/signal-surveys-and-terrain.md) | Wi-Fi, RTK, Bluetooth, mobile and GNSS heatmaps; estimated terrain; 3D view; history |
| 🧪 | [**Tests and diagnostics**](docs/features/tests-and-diagnostics.md) | Bluetooth campaign, telemetry, sensors and perception, blades and height, navigation test, border following with validated borders, mowing a zone painted with your finger |
| 📝 | [**Logs and local data**](docs/features/logs-and-data.md) | JSONL logs, ZIP export, what is stored on the phone |
| 📡 | [**Gateway on the robot**](docs/features/gateway.md) | **required**: Android phone or ESP32 that holds the Bluetooth link, stops the robot if the pilot goes silent, follows the route on its own and stops the robot if it falls off its back |
| 🏠 | [**Home server**](docs/features/home-server.md) | local web page with the robot's status, dependency-free Python |
| 🔧 | [**ESP32 hardware**](docs/features/esp32-hardware.md) | PlatformIO firmware, waterproof enclosure charged by contacts at the base |

Details, settings and validation status of each feature: **[docs/FEATURES.md](docs/FEATURES.md)**.

## How it works

```mermaid
flowchart LR
    subgraph Phone["Pilot phone · DumbyLuba"]
        UI["Compose UI"] --> Planner["Local planning<br/>(coverage, links, footprint)"]
        Planner --> Sim["Simulation"]
        Planner --> Follower["Route tracking<br/>+ safety guards"]
    end
    Follower -- "Wi-Fi · TCP 8766" --> GW["Gateway placed on the robot<br/>(Android or ESP32)"]
    GW -- "BLE · BluFi + protobuf" --> Robot["Mammotion mower<br/>(LUBA 2 AWD validated)"]
    Follower -. "Direct BLE · close range" .-> Robot
    Phone -. "HTTPS · optional" .-> Cloud["Mammotion cloud<br/>(map, status, camera)"]
    Relay["Relay phone"] -. "HTTP · 3 s" .-> Server["Home server<br/>(local web page)"]
```

1. **Map**: read from the robot over Bluetooth (or through the Mammotion account), then cached.
2. **Planning**: the phone computes passes, borders and links, and checks every move against the robot's footprint
   (690 × 513 mm) and the obstacles.
3. **Simulation**: the same route is replayed with a battery and recharge model.
4. **Execution**: the phone sends speed and rotation at 5 Hz (through the gateway placed on the robot), controls
   blades and height, and continuously monitors state, position, deviation, progress, bumper and lift. Mammotion's
   native planner is never used for mowing; only the final docking goes through the official return.

The protocol (BluFi + protobuf) comes from the work of [PyMammotion](https://github.com/mikey0000/PyMammotion), whose
schemas are included: see [docs/MAMMOTION_PROTOCOL.md](docs/MAMMOTION_PROTOCOL.md).

## Supported hardware

| Item | Required | Tested |
|---|---|---|
| Robot | **Mammotion mower**: full control on the LUBA 2 AWD (`Luba-VS…`, X series `Luba-VP…`), read-only on the other models | a single LUBA 2 AWD |
| Pilot phone | Android **8.0+** (API 26) with Bluetooth LE | Samsung Galaxy Z Fold |
| **Gateway placed on the robot** (required) | Android 8.0+ phone, or a LILYGO TTGO T-Call V1.3 (ESP32) or Olimex ESP32-S3-DevKit-Lipo (ESP32-S3, not tried yet) board, on the same Wi-Fi as the pilot phone | Redmi A1, T-Call V1.3 |
| Mammotion account (optional) | for camera video, remote map, native return and firmware | |
| Home server (optional) | any machine with Python 3.10+ on the local network | macOS |

### Supported robot models

| Model | Bluetooth name | Status | What works |
|---|---|---|---|
| **LUBA 2 AWD** | `Luba-VS…` | ✅ validated (a single robot) | everything: control, mowing, gateway, surveys |
| LUBA 2 AWD X series | `Luba-VP…` | ✅ unlocked (same platform and firmware as the LUBA 2 AWD; connection, map, camera and STOP checked on a 3000X) | everything, as the LUBA 2 AWD; vision obstacle zones (type 26) still avoided |
| LUBA AWD (LUBA 1) | `Luba…` | 🔒 read-only, tester wanted | same |
| LUBA 3 AWD | `Luba-VA…` | 🔒 read-only, tester wanted | same |
| LUBA mini AWD | `Luba-MN…`, `Luba-LD…` | 🔒 read-only, tester wanted | same |
| LUBA mini 2 AWD | `Luba-LA…`, `Luba-MD…`, `Luba-MB…`, `Luba-LS…`, `Luba-MS…` | 🔒 read-only, tester wanted | same |
| Yuka family | `Yuka…`, `Ezy-…` | 🔒 read-only, tester wanted | same, protocol differences expected |
| Other recent Luba | `Luba-HM…`, `Luba-ME…`, `Luba-TR…`, `Luba-SP…` | 🔒 read-only, tester wanted | same |

**Read-only** means the app refuses every motion, blade, blade-height and navigation command for that model, at the
last step before Bluetooth, whatever the screen. Each model is unlocked only after an owner has run the documented
tests on their robot, blades stopped first. Own one of them? Read
[supported models](docs/features/supported-models.md) and open a *Model compatibility report* issue.

Nothing guarantees it works with another firmware or another phone. Speeds remain in raw, uncalibrated units. The
robot's ultrasonic sensors are not used: only the bumper detects obstacles.

## Installation

### Prebuilt APK (simplest)

Each [GitHub release](https://github.com/cleborgne-pro/DumbyLuba/releases) provides the signed APK
(`dumbyluba-X.Y.Z.apk`), the ESP32 gateway firmware and a `SHA256SUMS` file. Download the APK on the phone and allow
installation from that source, or follow new versions with [Obtainium](https://github.com/ImranR98/Obtainium)
(source: `https://github.com/cleborgne-pro/DumbyLuba`). Install the same version on the pilot phone and on the Android
gateway phone. The published app also checks GitHub once a day and shows a new version in Me → About → Updates
([new versions](docs/features/interface.md#new-versions)).

The published app has the identifier `io.github.cleborgne_pro.dumbyluba`, signed with the certificate whose SHA-256 is
`1E:B9:BE:0C:37:2D:87:14:94:FB:6B:E8:CE:50:E3:F9:0A:0F:AC:5D:12:B0:44:77:9E:8B:D0:77:09:F2:65:9B`. Builds made from
source with the options below (debug, `fold`) keep the `fr.luba.poc` identifier and the debug key: they install next to
the published app, with their own data.

### Build from source

#### Prerequisites

- **JDK 17**;
- **Android SDK 37** (Android Studio or command-line tools), set in `local.properties`
  (`sdk.dir=/path/to/sdk`) or through the `ANDROID_HOME` variable;
- `adb` to install on the phone (developer options and USB debugging enabled).

```sh
git clone https://github.com/cleborgne-pro/DumbyLuba.git dumbyluba
cd dumbyluba
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # adjust the path
```

#### Option 1: debug APK

```sh
./gradlew :app:assembleDebug
adb install -r app/build.noindex/outputs/apk/debug/app-debug.apk
```

#### Option 2: build, test and deploy in one command

```sh
tools/deploy.sh             # build + tests + lint, install on every ADB device, launch
                            # (planner sweeps only if the branch touches the planner; DEPLOY_FULL_TESTS=1 forces them)
tools/deploy.sh --no-tests  # build only
DEPLOY_SERIALS=SERIAL tools/deploy.sh   # restrict to one device
```

Each run starts a **new ADB session**: the old server is stopped (`adb kill-server`) and a new one is started before
the build, then waits up to 20 s for the devices, wireless ones included (a server left running for hours stopped
seeing them). `ADB_KEEP_SERVER=1` keeps the running server. The devices are installed at the same time, each output
line prefixed with its serial number.

`deploy.sh` builds the `fold` variant (not debuggable, hence faster at computing routes, signed with the debug key so
it can update an existing install) and checks that the app starts without crashing. Lint runs on the app sources
(`lintFold`); the variant skips the "lint vital" pass, which would analyse the same sources again at each assembly.

#### Option 3: signed release

```sh
cp keystore.properties.example keystore.properties   # then fill in the keystore (not versioned)
./gradlew :app:assembleRelease
```

Without `keystore.properties`, the release APK is built unsigned. The release variant uses the published identifier
`io.github.cleborgne_pro.dumbyluba`: signed with another key, it cannot update the app installed from GitHub.

### Gateway and optional components

| Component | Installation |
|---|---|
| **Android gateway** (required, or ESP32) | install the same APK on a second phone, then Service → Wi-Fi gateway → *Gateway on the robot* ([guide](docs/features/gateway.md#setup-with-two-android-phones)) |
| **ESP32 gateway** (alternative to the phone) | `cd firmware/esp32-gateway && pio run -e tcall -t upload` (T-Call) or `pio run -e s3lipo -t upload` (Olimex ESP32-S3-DevKit-Lipo), or without PlatformIO, T-Call only, the release `esp32-gateway-X.Y.Z-full.bin`: `esptool.py --chip esp32 write_flash 0x0 esp32-gateway-X.Y.Z-full.bin` ([guide](firmware/esp32-gateway/README.md)) |
| **ESP32 diagnostics** | `cd firmware/esp32-diag && pio run -t upload` ([guide](firmware/esp32-diag/README.md)) |
| **Home server** | `python3 home-server/server.py --data home-server/data/relay.sqlite3` ([guide](home-server/README.md)) |
| **ESP32 enclosure charged by contacts** | STL parts and shopping list in [hardware/luba-esp32-dock](hardware/luba-esp32-dock/README.md) |

PlatformIO installs without administrator rights: `python3 -m venv /tmp/espvenv && /tmp/espvenv/bin/pip install platformio`.

## Quick start

On a fresh installation, an assistant asks what the phone is for (pilot, phone on the robot, test next to the robot,
demo) and walks through permissions and pairing; the home screen then lists the steps **Before the first mowing**
([getting started](docs/features/getting-started.md)). By hand:

1. **Close the Mammotion app**: the robot accepts only one Bluetooth link at a time.
2. **Place the gateway on the robot**: on the gateway phone, Service → **Wi-Fi gateway** → role **Gateway**
   (*Gateway on the robot*) and tap **Battery** to exempt the app; its home screen then shows the pairing QR code
   ([guide](docs/features/gateway.md#setup-with-two-android-phones); ESP32:
   [firmware](firmware/esp32-gateway/README.md)).
3. On your phone: grant the permissions (notifications on Android 13+), then Service → **Wi-Fi gateway** → **Pilot**
   (the default) → **Scan the gateway QR code** (or pick the gateway in the list and enter its code). Scanning for
   and connecting to the robot then go through the gateway: tap the robot in Service → **Bluetooth connection**.
   (Next to the robot, piloting without a gateway, over direct Bluetooth, is enough for a first test.)
   Then Service → **Check the setup**: Wi-Fi, gateway, robot, placement and safety, link by link
   ([getting started](docs/features/getting-started.md)).
4. Device tab → tap the map thumbnail (**MY MAP** card) to open the map, then **Map** button → **Read the robot
   map**. No robot at hand: **Try the demo**.
5. **Mow** → tap the zones in order → **Next** → adjust the **Task settings** → **Route preview** → **Simulate** to
   see the full route, recharges included.
6. Before any mowing, on your robot: Service → **Command cutoff** (does the robot stop on its own if the app
   freezes?), then **Manual control** and **Navigation test**, blades stopped.
7. From the simulation bar, **⋯** → **Run this route** → **Follow, blades stopped**: the robot drives the route
   without cutting. Keep your finger near **STOP**.
8. Once everything is under control: **Start** from the preview for real mowing.

Detailed procedure for the first test: [docs/MILESTONE_1_TEST.md](docs/MILESTONE_1_TEST.md).

## Development and tests

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug   # build, JVM/Robolectric tests, lint
tools/check.sh quick     # reduced suite (without the planner sweeps on the reference map)
tools/check.sh planner   # planner sweeps on the reference map only (all zones, angles, spacings)
tools/check.sh full      # build + tests + lint (after quick, only the sweeps run)
tools/check.sh auto      # what deployments and session checks run: full when the branch touches the planner
```

- Every planner change is validated on the reference map
  `app/src/test/resources/planner-reference-map.json` (`ReferenceMapPlannerTest`, `ReferenceMapPlannerZamboniSpiralTest`), in addition to the synthetic tests.
- Firmware: `pio test -e native` in `firmware/esp32-gateway` (core tests on the computer).
- Home server: `python3 -m unittest discover -s home-server/tests -v` and
  `node --test tools/relay-map-test.cjs tools/relay-web-test.cjs`.
- Style: `./gradlew :app:ktlintCheck` (reduced high-signal rule set, `.editorconfig`); `ktlintFormat` fixes import
  order and trailing spaces.
- Continuous integration: `.gitlab-ci.yml` only builds the fold variant on every push and merge request; lint and
  tests run locally with `tools/check.sh`. The signed release stays on the maintainer's machine.
- Screenshots (Robolectric, no device):
  `./gradlew :app:testDebugUnitTest --tests '*UiShots*' --tests '*UiScreenshotTest*' -PuiShots=/tmp/captures`,
  then `tools/export-screenshots.py` to update `docs/images/` (instructions at the top of the script).
- Planner benchmarks and analyses: `tools/benchmark-*.sh|py` and `tools/analyze-*.py` scripts.

## Repository layout

```
.
├── app/                     Android app (fr.luba.poc)
│   └── src/main/java/fr/luba/poc/
│       ├── ble/             GATT link, send queue, route tracking, guards
│       ├── protocol/        BluFi, protobuf commands, telemetry, error codes, command policies
│       ├── map/             Map, preview, coverage, signal surveys, terrain
│       ├── planning/        Single planning engine (orientation, order, links, evaluation)
│       ├── simulation/      Simulator, route tracking, recharge, docking, resume, bypass
│       ├── obstacles/       Learned obstacles and learning on contact
│       ├── difficulty/      Encountered obstacles, difficulties heatmap, presumed obstacles
│       ├── history/         Task history, actual track, estimate calibration
│       ├── mowing/          Working hours, Mammotion task state, firmware route reading
│       ├── diagnostics/     Supervised tests, command cutoff, lift detection
│       ├── gateway/         Wi-Fi ↔ BLE gateway (roles, protocol, safety)
│       ├── autonomy/        Autonomous route tracking by the gateway
│       ├── relay/           Relay to the home server, foreground service keeping the link in the background
│       ├── auth/            Mammotion account (OAuth, MQTT, filtered read-only)
│       ├── camera/          Robot camera (Agora Web SDK in a WebView)
│       ├── weather/         Rain radar and forecast
│       ├── alerts/          Local notifications
│       ├── manual/          Joysticks
│       ├── i18n/            Bilingual text helper (English / French)
│       └── ui/              Screens, theme and shared components
├── firmware/                ESP32 gateway and diagnostics (PlatformIO)
├── hardware/                ESP32 enclosure charged by contacts (STL, CAD, 3D viewer)
├── home-server/             Python home server (dependency-free)
├── docs/                    Features, protocol, design, test procedures
└── tools/                   Build, ADB deployment, benchmarks, error-code table generation
```

## Documentation

- **[Features](docs/FEATURES.md)**: one page per feature, with access, settings, safeguards and validation status.
- **[Technical documentation index](docs/README.md)**: protocol, planning, execution, gateway, test procedures.
- Entry points: [Mammotion protocol](docs/MAMMOTION_PROTOCOL.md) ·
  [Mammotion account](docs/MAMMOTION_ACCOUNT.md) · [planner architecture](docs/path-planning/ARCHITECTURE.md) ·
  [gateway](docs/ANDROID_GATEWAY.md) · [first test](docs/MILESTONE_1_TEST.md).
- [CHANGELOG](CHANGELOG.md) · [Third-party references and licenses](THIRD_PARTY.md).

## Project status

Proof of concept developed and tested on **a single** LUBA 2 AWD (the other models are read-only, see
[supported robot models](#supported-robot-models)), with a Samsung Galaxy Z Fold as the pilot and a
Redmi A1 or a LILYGO T-Call (ESP32) as the gateway. Many features are validated in simulation and JVM tests (about
230 test files), but only partly in the field. Each [feature](docs/FEATURES.md) page states what has actually been
verified; the [milestones](docs/FEATURES.md#milestones) table summarizes progress.

## Data and privacy

- The Bluetooth link needs neither an account nor a secret; map, obstacles, surveys and logs stay in the app's private
  storage ([details](docs/features/logs-and-data.md)).
- The Mammotion account is optional. Credentials and session are encrypted on the phone (Android Keystore) and sent
  only to Mammotion's servers.
- Weather sends the garden's position (to within about ten meters) to Open-Meteo and downloads the surrounding
  RainViewer radar tiles; the camera loads Agora's web SDK. The home server and the gateway are meant for the local
  network only.
- No telemetry is sent to the project's authors.

## FAQ

<details>
<summary><b>Why not just use the Mammotion app?</b></summary>

The official app remains the reference for everyday use. DumbyLuba adds what it does not do: remote control with the
camera, a route chosen and simulated before setting off, signal coverage maps, a zone painted with your finger, a
remembered last position, a photo of the obstacle after a contact, debug tools
([details](#what-the-official-app-does-not-do)).
</details>

<details>
<summary><b>Why is a device needed on the robot?</b></summary>

The LUBA's Bluetooth only reaches a few meters and the robot accepts only one link at a time. An Android phone (an old
model is enough) or an ESP32 board placed on the robot holds that link at close range; your phone talks to it over
Wi-Fi. With a phone, the gateway can even follow the route on its own if Wi-Fi drops, and it provides the
accelerometer used for terrain. See [gateway](docs/features/gateway.md) and the
[ESP32 enclosure charged at the base](hardware/luba-esp32-dock/README.md).
</details>

<details>
<summary><b>Does the robot avoid obstacles before hitting them?</b></summary>

No. The ultrasonic sensors are not available: the known protocol only publishes their health status, no distance.
Only the bumper is used: on contact, the robot stops, backs off, takes a photo of the obstacle and bypasses it. Fixed
obstacles can be saved so that later mowing sessions avoid them in advance ([obstacles](docs/features/obstacles.md)).
</details>

<details>
<summary><b>Do I need a Mammotion account?</b></summary>

No. Mowing, planning and control work over Bluetooth without an account. The account adds remote map reading, the
camera, native return to base without Bluetooth, and firmware updates. Me → **Local mode (without Mammotion account)** hides the account
entries and sends no request to the Mammotion cloud ([local mode](docs/features/mammotion-account.md#local-mode-without-account)).
</details>

<details>
<summary><b>Does the robot stop if the phone crashes?</b></summary>

This has **not been demonstrated** in general: that is precisely the purpose of the Service → **Command cutoff** test,
to run on your own robot and firmware. With a gateway, the gateway stops the robot if the pilot goes silent for more
than 2 s (except during autonomous tracking).
</details>

<details>
<summary><b>Does it work with other Mammotion robots?</b></summary>

Not fully yet. Every Mammotion mower (LUBA 1, LUBA 3, LUBA mini, Yuka…) is recognized and connects in
read-only mode: telemetry, map, camera and diagnostics export, without motion or blades. Only the LUBA 2 AWD
(`Luba-VS…`) and its X series (`Luba-VP…`) are validated for control. Each other model will be adapted with the help of its owners: see
[supported models](docs/features/supported-models.md) to send a compatibility report.
</details>

<details>
<summary><b>Which languages does the app support?</b></summary>

English and French: the interface follows the phone language (English by default, French on a French device), or
the language chosen in the app (Me → Language: System / English / Français).
Translations into other languages are a welcome contribution.
</details>

## Contributing

Contributions are welcome: test reports on other robots or firmware versions, fixes, porting the firmware to
ESP32-S3, translations… Read [CONTRIBUTING.md](CONTRIBUTING.md) before proposing a change: the project drives a machine
with blades, so safety comes before features. Report security vulnerabilities privately ([SECURITY.md](SECURITY.md)),
not in a public issue.

## License and acknowledgements

Copyright © 2026 Cyril Le borgne and the DumbyLuba contributors.

Distributed under the **GNU GPL v3.0** (`GPL-3.0-only`, see [LICENSE](LICENSE)), because the app includes the protobuf
schemas from [PyMammotion](https://github.com/mikey0000/PyMammotion), under the same license. Sources, third-party
licenses and services used: [THIRD_PARTY.md](THIRD_PARTY.md).

Thanks to the authors of PyMammotion and Mammotion-HA, without whom the protocol could not have been understood.
"Mammotion", "LUBA" and "Yuka" are trademarks of Mammotion, mentioned only to indicate compatibility. DumbyLuba is
an independent project, not affiliated with, endorsed by or supported by Mammotion.
