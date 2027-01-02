# Version history

The current version is the `versionName` in `app/build.gradle.kts`. The version is only bumped for a GitHub release; changes made since the last version are
listed in the `Unreleased:` entry at the end of this file until then. Details of recent versions are in the documents under [docs/](docs).

Version 0.3.0: touch zoom/rotation/panning, Lines and Checkerboard modes, outer border and no-go passes (orange). Computation compared across several orientations and directions, with safe links only. STOP in the Debug panel. See `docs/MAP_PREVIEW_TEST.md`.

Version 0.4.0: multi-zone selection (map and chips), computation progress per zone, rounded map with floating controls and a preparation panel. Each zone keeps its own orientation and sections; no invented inter-zone links.

Version 0.4.1: border passes are now taken out of the blue routes and drawn separately, as orange dashes (outline lap and no-go). The perimeter lap is still counted in the estimated meters, but the preview no longer mixes it up with the mowing rows.

Version 0.4.2: the preview is drawn as stripes to the scale of the robot's cutting width (0.40 m by default, adjustable). Since each pass is drawn separately and semi-transparent, overlaps get darker and gaps show up. Borders are drawn the same way in orange, with a thin line for the theoretical path.

Version 0.4.3: palette reworked to stay neutral against the green of the zones. Cutting grid in semi-transparent white, borders in semi-transparent beige, 1 px opaque center line (theoretical path), borders drawn solid instead of dashed. The 1 px center line is opaque white.

Version 0.4.5: the number of passes on the outer border and on no-go outlines is adjustable (1 to 4). The rings are concentric: each additional pass is offset inward by the spacing, so never closer to the limits than the safety margin. The border not touching the outline is explained by this margin: the robot's center stays "margin" away from the limit and the cutting stripe is 0.40 m wide, so an unmowed ring of half-width remains around the outline. Reducing the margin (0.3 m) shrinks it; this is a safety choice, not a drawing defect.

Version 0.4.6: the map takes the full screen height (no more scrolling below the map on the Map tab). Zones, mode, settings and the GENERATE button are grouped in a dialog opened by the floating button. The loading dialog is removed: the route is drawn live on the map as the orientation search progresses (partial previews published by the planner).

Version 0.5.0: UX/UI overhaul inspired by the Mammotion app. A single theme (`ui/theme`) sets the signature green palette, light backgrounds and rounded corners; shared components (`ui/components`) provide cards, stat tiles, status chips and label/value rows. Navigation moves to a bottom bar with four tabs (Home, Map, Robot, Account): the home screen shows the robot's state, a clickable map preview and telemetry as tiles; the diagnostics panel is split into sub-tabs (Robot, Tests, Blades, Logs, Settings); the Account screen takes over the Mammotion login cards. The emergency stop remains reachable without scrolling (dedicated button at the top of the home screen and of the Robot panel), on a red background like the stop in the original app. No diagnostics function is changed: this is a reorganization and a reskin.

Version 0.5.1: dialogs become full width (`LubaDialog` component, reduced margins, scrolling content and actions pinned at the bottom) and checkboxes adopt the brand green through `LubaCheckbox` / `LubaCheckRow` (the whole row is clickable, light green background when the option is on).

Version 0.5.2 to 0.5.5: styling pass — map colors centralized in the theme, spacing grid and `LubaSection` sections, `ResultRow` / `SliderRow` / `EmergencyButton` / `LegendSwatch` components, harmonized STOP, then readability of the UI code (`ConnectionState` and `ShapeKind` enums, single French formatting, `MapScreen` reviewed).

Version 0.6.0: dark theme following the system theme by default, with a System / Light / Dark choice in Debug panel → Settings (choice remembered). Palette, shapes, shared components and map adapt to both themes; label plurals fixed ("1 zone", "3 zones").

Version 0.7.0: supervised random walk in Debug panel → Navigation (real robot, random segments with STOP between each segment, live map with robot and track when available, optional mowing with OFF check and ON confirmation). Bounded `DrvMotionCtrl` command, continuous guards, maximum radius and zone confinement, measurements of displacement and stopping delay to calibrate the raw units.

Version 0.7.1: blade start fixed based on real logs — two-step sequence (manual mowing mode then discs) with the command held, zero speeds suppressed during the start phase (idleness that blocked the start on firmware 1.30), alternative `SysKnifeControl` command (upstream joystick) available for testing, decoding of `knife_status` / `cutter_mode`, and random-walk mowing that tolerates the disc starting while driving. See [BLADE_TESTS.md](docs/BLADE_TESTS.md).

Version 0.7.2: supervised automatic navigation with or without blades (single-tap start), separate height feedback with manual observations, and a Debug Obstacles tab (stationary bumper / learning). Handling of **local** point obstacles (swing leg, tree, post, hole, low branch, other): learning by slow approach with bumper contact, immediate STOP and position estimated from RTK + heading + LUBA geometry, save proposal, then manual editing of position / radius / margin and incident history. No Mammotion no-go zone is created: obstacles live in the app's private file, are drawn on the map and weigh on the planner through a reserve disc (physical radius + margin + 0.43 m turning envelope). See [navigation](docs/NAV_RANDOM_TEST.md), [height](docs/BLADE_TESTS.md) and [obstacles](docs/OBSTACLE_TESTS.md).

Version 0.8.1: harmonized UI flow. Compact STOP above the navigation when a link or a test is active, hidden when disconnected; home screen with the next step and access to the connection; fixed Robot tabs with separately scrolling content; map options grouped and a single floating button with the grass icon giving access to robot mowing or the optimized preview, zone selection directly in the native preparation. Mowing follows the steps zone choice / preparation / supervision / verification. Obstacles follow detection / proposal / management, with delete confirmation. Adaptive-height buttons, accessible checkboxes and keyboard-friendly dialogs. No change to robot commands and no additional physical validation.

Version 0.9.0: **DumbyLuba** identity, Gradle project name and Android label renamed. Vector adaptive icon (robot and grass), Android 13+ monochrome variant, animated Android 12+ system splash and a short, interruptible Compose intro on a forest background with a garden drawing and the name appearing. The `fr.luba.poc` identifier stays the same so that the existing install is updated with its data. Historical APK names are unchanged.

Version 0.12.0: **LubaBrain** map (local outline fixes, geolocated incidents and proposals). **Removed in 0.22.0**: computation uses the robot's map and the learned local obstacles directly; the feature will be redone later.

Versions 0.10 to 0.11: mowing simulation, orientable base and docking, passages and links, real BLE route, cloud session and position through the API. Versions 0.13 to 0.24: single trajectory engine, continuous mowing, start nearest the robot, geometric cache and fast computation on the Fold, Mammotion-style screens, premium home screen, robust tracking with remembered calibration. Details are in the documents under [docs/](docs).

Versions 0.25 to 0.27: gateway placed on the robot (Redmi A1 then ESP32 LILYGO T-Call) with autonomous route tracking and safety stop, terrain and slope surveys, Optimized mowing mode per zone part, interface overhaul, live map, live robot camera and obstacle photo after a contact, ultrasonic probe, return to base and firmware update through the Mammotion account. Before publication: real data removed from test fixtures, Mammotion product photo replaced by an original illustration, ESP32 access point password unique to each board.

Version 0.31.0: **adjustable start point** in the route preview. By default mowing starts nearest the robot; **Change** then a tap on the preview map recomputes the route from that point (in a chosen zone, moved to the nearest free point where the robot can pivot). **Save for <zone>** remembers this point as the zone's default start: it applies when the zone is mowed first, otherwise the start stays nearest the robot. **Nearest** and **Forget saved start** go back to the default behavior. See [preparing a mowing session](docs/features/mowing-preparation.md#start-chosen-or-saved-per-zone).

Version 0.32.0: **signal surveys in Service**. The survey is automatic: every robot move (mowing, move to point, return to base, manual control) feeds the continuous signal map. Service → **Signal surveys** shows its status (version, measurements, measured layers), a colored preview, the history and **Show on map**; the dedicated run (large loop or grid, blades stopped) remains available from this page and is no longer a **Mow** mode. On the map, the **Layers** button returns to the side bar: the layer bar stays visible even without a survey ("No survey on this map", access to the history), the continuous map is also overlaid on the Mammotion account map or on a map re-read in the same frame, and a survey from the history can be overlaid on the map (**Show on map**, cross to go back to the continuous map).

Version 0.33.0: **photo of the actual robot model** on the home screen and at the top of the Service tab, instead of the generic illustration. The model (LUBA AWD, LUBA 2 AWD, LUBA 3 AWD, LUBA mini AWD, LUBA mini 2 AWD) is deduced from the Bluetooth name prefix or the Mammotion account product key, and its name is shown under the MAMMOTION overline. Unknown model or recent Luba without a photo: generic illustration. See [interface](docs/features/interface.md#device-home).

Version 0.33.1: **terrain no longer inverted**. The automatic orientation of the gateway phone is deduced from the thrust of the robot's starts and stops; since the tilt arrives about 1 s later than the position, the thrust fell on the 2nd measurement of the pass and the orientation found was flipped by 180°: blue (low) on high ground, brown (high) in hollows. Each start now compares the first 3 measurements of the pass with the next 3 (and each stop the last 3 with the previous 3); an inconsistent result is no longer kept, and those measurements are excluded from the terrain. An orientation **Saved** by the flat-ground reference while the terrain was inverted remains wrong: choose the phone's actual position, then redo the reference. See [terrain](docs/RELIEF.md#phone-orientation-automatic).

Version 0.34.0: **mowing history and end-of-mowing report**. Every real mowing session (blades running) is measured from launch to finish: duration off and on charge, battery consumed and recharged, recharges, cut distance, obstacles bypassed and resumes, against the estimate frozen at the start (computed with the robot's actual battery). At the end, a **report** opens (with a "Mowing finished" notification): estimated and actual duration and recharges with a verdict (on target within ±10%, X% longer or shorter), observed battery life, recharge speed and duration factor. Service → **Mowing history** lists the last 200 mowing sessions and reopens each report. **Later estimates adapt**: duration factor (pivots, links, returns), battery life and recharge duration observed over the robot's 8 most recent sessions replace the settings once there are enough measurements; a trial mowing session can be excluded. See [mowing history](docs/features/mowing-history.md).

Version 0.34.1: **a single camera thumbnail on the map**. The live view was shown both at the top right and at the bottom left, where it flickered: the fallback thumbnail (player shown to decode obstacle photos) fought over the player with the map's thumbnail while the stream was opening, and reappeared when the view was hidden. It is no longer shown when the map or manual control shows the view (as soon as it loads), nor for the stream of the hidden view. No more crossed-out camera icon: the map thumbnail no longer has a close button and the camera button keeps the same icon, green when the view is shown. Status messages are replaced by a loading animation (green arc around a camera) until the first frame; an impossible stream keeps a short reason. See [camera](docs/CAMERA.md#live-view-on-the-map).

Version 0.34.2: **camera no longer stuck loading**. The app could open as two stacked instances: the notification of the gateway, the relay or the robot link (and the deployment check) launched a second window instead of reopening the first. Each requested the video stream and they fought over the single player: the hidden one kept it (frame decoded into a 0×0 px area) and the second token reset the first frame, hence endless loading on the map. The app now has a single window, reopened by the notifications. See [camera](docs/CAMERA.md#live-view-on-the-map).

Version 0.34.3: **the simulation leaves the base like the robot**. Every departure from the station (first departure and resume after recharge) starts with the *Leaving base · slow forward* phase: straight line from the base to the link point at 0.1 m/s, without pivoting, like the real exit, then a link at normal speed. This duration is included in the reserve checked before each resume and in the estimates. The simulation also sets off as soon as the return threshold + 10 points is reached, like real mowing, instead of waiting for the resume threshold. The automatic pause in the background is shown in the log, and the base exit, the end and any blockage (with its cause) are written to the diagnostics. See [simulation](docs/features/simulation.md) and [MOWING_SIMULATION](docs/MOWING_SIMULATION.md#leaving-the-base--0343).

Version 0.35.0: **tight obstacle bypass, on the most favorable side**. After a contact (or an obstacle added during the mission), the remaining route is no longer linked through the navigation's comfort ring (≈ 1.2 m from the obstacle's center, first path found): each link first tries a tight detour — tangent, arc and tangent around the obstacle (≈ 1 m from its center) — on the left and on the right, checked by the same controls as the mission (safe area, envelope, pivots, tracking reserve). The side chosen is the cheapest: length and pivots, heavily penalized within 1.5 m of a zone edge, an exclusion or a saved obstacle, hence **the inner side near an edge**. With the blades stopped, the 50 cm rule at edges still takes priority. Bypasses are 5 to 16% shorter on the reference zones. The tracking message and the log (`route_obstacle_bypass` → `detours`) state the side. See [bypass](docs/OBSTACLE_BYPASS.md#tight-detour-and-side-choice-since-0350).

Version 0.36.0: **obstacles encountered on the map and difficulties heatmap**. Every bumper contact during an autonomous move is recorded with the object's estimated position, the bypass side and the photo taken after the back-off; stuck events, **wheel slip** (new detection, relative to the robot's usual progress, without stopping), lifts, lack of progress and route deviations too (`filesDir/difficulties.json`). On the map, two layers: **Obstacles** (contacts, card with photo on tap, **Dismiss** or **Save obstacle**) and **Difficulties** (heatmap). Taken into account in later routes: an object hit twice at the same spot becomes a **presumed obstacle** avoided by the preparation, blades-stopped moves go around difficult areas when the detour stays reasonable (×1.5 + 4 m), and bypasses pick the least difficult side. Settings and list in Service → Obstacles. See [obstacles encountered and difficulties](docs/DIFFICULTIES.md).

Version 0.37.0: **obstacle simulation driven by the real navigation, shorter transit after a contact**. In Service → Obstacle simulation, the simulated robot no longer moves edge by edge with a pivot at each vertex (uncorrected line deviation, erratic headings on finely cut borders): it is driven by the real mowing's tracking module (`PathFollower`, predicted pose, blade ranges, confirmed arrival, 30 cm safety stop) at the set forward speed, on a mechanical model of the LUBA 2 (`SimulatedRobot`, shared with the execution bench). Real mowing and simulation: an obstacle met during a **move without mowing** (link, access, return to base) no longer leads back onto the line just behind it; the whole move is recomputed by the shortest path to its destination (10.0 m instead of 13.7 m on an L-shaped transit; repaired routes never longer on the reference zones). See [bypass](docs/OBSTACLE_BYPASS.md#non-mowing-transit-direct-link-to-the-destination-since-0370).

Version 0.37.1: **robot icon faithful to the simulation**. The displayed pose always glided over 950 ms toward each new position (the real robot's rate, 1 Hz); the simulation publishes one every 50 ms, and each glide started again from the displayed pose: the icon stayed ≈ 1 s behind the simulated robot (10 to 40 s of route in fast playback), cut corners and its heading lagged, while the simulated robot followed the line correctly. The glide now lasts the observed interval between two positions (at most 950 ms): unchanged for the real robot, the icon goes through every simulation pose (route deviation in a right angle: 1.87 m → 0). Applies to obstacle simulation, mowing simulation and camera following on the robot.

Version 0.38.0: **fixes from the Oct 14 tests**. No more camera crash when the activity is recreated during an obstacle photo or a live view: each screen has its own container for the single player (`CameraPlayerView`), and the fallback thumbnail is no longer composed twice. The bypass interrupted that morning came from this crash. Any non-nominal robot protection (self-check 25 on Oct 14, and no longer only 11) can be unlocked without motion from the map, and the self-check details are requested from the robot and recorded in the log; the joystick states the exact reason for its stop. The gateway docks by itself through the official Mammotion return when the Fold is unreachable at the end of a return to base (same conditions as the Fold), and the Fold, when it comes back, only monitors. The pilot phone's Wi-Fi state is recorded in the log and cited in link drops; a status point is logged every 30 s during retries; gateway losses are no longer presented as "BLE loss" or "gateway silent". The Fold and the Redmi keep their Wi-Fi active during tracking. The gateway's tracking events reach the Fold with their fields (pose, heading, deviation).

Version 0.38.1: **border following in its own menu, an obstacle in front of the base no longer blocks routes**. Border following leaves debug mowing (no more Painted zone / Border selector). It has its own entry, Service → Robot motion tests → **Border following**, just below the navigation test. During the Oct 14 tests, an obstacle saved 82 cm from the station's approach point made every computation fail with "Base entry axis outside the accessible passage": its 30 cm margin forbade the pivot in front of the base. `DockClearance` now reduces the margin of a learned obstacle near the docking corridor just enough for that pivot (here 30 → 17 cm), without ever reducing its physical radius. The rule applies to computation (mowing, border, painted zone, recharge) and to the real tracking guards (Fold and gateway); the `obstacle_dock_margin` event is logged at launch. An object physically too close to the corridor is refused with a message naming it. See [obstacles near the base](docs/features/obstacles.md#obstacles-near-the-base).

Version 0.38.2: **mowing route preview possible again with an obstacle in front of the base**. 0.38.1 adjusted the margin of a learned obstacle near the docking corridor for navigation and border following, but the pass planner still received the full margin. Result: the map preview failed for every zone ("No accessible safe entry" with the robot charging, "No accessible complete order" otherwise). The adjusted margin is now passed to the map preview, the painted zone and the obstacle simulation (`DockClearance.planning`). Test `DockObstaclePreviewTest`: real station and obstacles from Oct 14, Aire de jeux and every zone, robot charging or in the garden.

Version 0.38.3: **robot animation stable while zooming**. On the obstacle simulation map, the first finger of a pinch was taken for a tap: the object jumped under the finger, the simulation was reset and the robot disappeared from the route. A stroke (or placing the object) now only starts once the gesture is recognized as single-finger (dragged beyond the touch slop, or tap released); painted zone and border following benefit as well. On the Map screen, the robot's position (part of the framing) restarted the gesture detector on every reading and cut off the ongoing pinch during a route. Finally, in fast playback, the wheel lugs — visible once zoomed in — turned randomly or backwards (stroboscopic effect): each side now advances by at most 40% of a step per frame (`WheelOdometerTest`).

Version 0.39.0: **route exits recovered, bypasses with tracking tolerance**. On Oct 14 at 14:17, at the end of a bypass, the robot pivoted right at the edge to resume the border pass. The gateway stopped ("Robot envelope outside the safe corridor", 14 cm deviation) and mowing with it. Now a route exit (route deviation, envelope outside the corridor, return drift outside the safe zone) no longer ends mowing: STOP, blades stopped, **straight back-off along the track** until the chassis is back inside the zone, then a **blades-stopped link** to the route and resume (`DriftRecovery`, `route_drift_recovery` event). This applies to the Fold as well as the gateway. A new exit at the same spot rejoins the route 1 m further on; the stop is kept on the 4th consecutive exit at the same spot or after 30 resumes. Bypasses now keep **15 cm of tracking tolerance** (`TrajectoryPlanner.FOLLOW_TOLERANCE_M`) between the chassis and edges, exclusions and obstacles, including the pivot back onto the pass: detours 1.18 m from the object instead of 1.01 m, and the pass resumed further on when the return point is too tight. The obstacle simulation restarts with a heading to reconfirm after each back-off (like a new real tracking session) and can apply the same footprint check as the gateway. Tests: `DriftRecoveryTest`, `ZoneExit20261014Test` (real map and route from the log).

Version 0.39.1: **obstacles hit again are bypassed, mowing settings remembered, perimeter inset up to 1 m**. During the mowing sessions on the afternoon of Oct 14, the bypass was computed but did not succeed. The robot sometimes republished the same contact with another timestamp (entry counter unchanged): taken for a second contact, it stopped the mission at the start of the back-off. `RobotErrorMonitor` now relies on that counter (Fold and gateway). Through the gateway, the back-off stopped with "BLE interrupted": its keep-alive commands piled up; they are now periodic, as during the photo and the stop wait. A contact less than 4 h old becomes a presumed obstacle ("Obstacle hit recently"): resuming an interrupted mowing session and the next mowing session no longer head straight for the object. The guard of an obstacle the route already bypasses tolerates 15 cm on its margin, never on its physical radius (`FollowObstacleGuard`, Fold and gateway): heading noise during a pivot stopped mowing ("Local obstacle within the robot envelope"). Mowing task settings (height, speed, mode, spacing, laps, border order, recharge thresholds) are kept from one task to the next and across restarts (`MowingTaskStore`), like the travel speed. The outer lap inset (5 cm to 1 m) is shown with the height and speed; border following also accepts up to 1 m and starts from the mowing inset.

Version 0.39.2: **perimeter inset of 50 cm to 1 m accepted again**. Since the outer lap inset became adjustable up to 1 m next to the height and speed, mowing the Piscine was refused ("Residual area … m²; threshold or reference not reached"): the strip deliberately left along the outline counted as unmowed, and coverage dropped to 89% (50 cm) or 74% (1 m), below the 95% threshold. The area to cover (`PlanningTerrain.target`) now follows the outer lap's path: outline shrunk by the inset, corners and bottlenecks rounded by one robot length, widened by the historical 8 cm inset. The interior is still subject to the 95% threshold; with the 8 cm inset, nothing changes. Test `OuterOffsetCoverageTest`: Piscine with the saved obstacle and the objects hit on Oct 14 (50 cm and 1 m, 1 and 2 laps), and the 7 reference zones at 50 cm and 1 m (narrow Figuier and Potager included).

Version 0.40.0: **recorded outlines = outer side of the robot**. Zone limits and no-go zones recorded by the robot describe the outer edge of the chassis, not its center. All center paths therefore stay **at least half a width (25.7 cm)** from the outline (`RecordedBoundary`):
- outer lap at 25.7 cm plus the set margin;
- no-go laps at 25.7 + 5 cm, compared with 8 cm before, when the robot entered them by 18 cm;
- passes and links never closer.

During a pivot or a tracking deviation, the chassis may overhang the outline by at most 15 cm; this is the area used by the Fold's and the gateway's footprint checks. The "Outer lap inset" setting (25 cm, measured from the center) becomes **"Outer lap margin"**, measured from the robot's side: 5 cm by default, new key, hence a center at 30.7 cm. The survey lap margin becomes 10 cm, and border following also measures the deviation from the robot's side. Coverage is counted on what the blades can reach: a 5.6 cm strip along the outlines, set margins and corners rounded to the pivot radius excluded. The reference zones stay above 95%. Laps impractical for the chassis (no-go too close to the limit, passage narrower than the robot) are skipped instead of refusing the whole computation. A robot stopped too close to an edge to pivot first backs out straight along its axis. A route segment kept to the end finishes exactly on the base's approach point.

Version 0.40.1: **outer lap margin applied to no-go zones and passes** (bumper contacts at the border, Oct 14). A no-go zone's lap stayed half a width + 5 cm from its outline whatever the set margin (8 cm from the center before 0.40.0): it now follows the **outer lap margin**, like the perimeter lap, including where the perimeter runs along a no-go zone. Passes stay behind this lap (10 cm from the loop): the bumper stays at least at the no-go zone's set margin at the end of a pass. Without a lap (none requested or lap abandoned), passes ignored the margin and stopped at the pivot radius: they now stop at the lap distance + 20 cm, as behind a lap. Two no-go zones closer than twice this distance are bypassed by a single lap (an isolated lap passed less than half a width from its neighbor). The area to cover follows these strips. Pass cutting falls back to JTS's robust overlay when the classic one fails on the rotated area (Enfer at 1 m). With the app's default margin (5 cm), plans are identical to those of 0.40.0. Tests: `NoGoOffsetTest` (including two neighboring no-go zones), `CoveragePlannerTest`; `RoutePlanningTest` (Fosse) moves to the app's default margin, and the Fosse chimney (`OptimizedModeTest`) is detected down to y = −1.5 m.

Version 0.40.2: **resuming a mowing session interrupted after a contact possible again** (Oct 14, 17:31). Mowing had stopped during the back-off following a bumper contact ("Back-off deviation >12 cm", 55% mowed). Since 0.39.1, that contact immediately becomes a presumed obstacle (less than 4 h old), placed on the interrupted stripe; the resume re-prepared the saved preview with the presumed obstacles and difficult areas *of the moment*: the stripe crossed the new obstacle's reserve and preparation failed ("Resume impossible: Route outside the safe area"), or produced another plan refused by the footprint check. No trace of it remained in the diagnostics. The save now keeps the **presumed obstacles and avoided areas from the start** (`MissionAvoidance`), reused at each resume; for an older save (including the one from Oct 14), they are recomputed as of the start date, without the difficulties that occurred since. Saved obstacles remain those of the moment (a change still refuses the resume). A presumed obstacle that appeared since is bypassed during tracking ("Obstacle added on the route"), as intended since 0.39.1. A resume preparation failure is now logged (`simulation_preparation`, `RESUME_FAILED`). Tests: `MissionResumeAvoidanceTest`.

Version 0.41.0: **detailed mowing bar, pivots on slopes tolerated, passes stopped in the middle of the lap** (mowing on Oct 15, Jardin d'Eden).
- **Mowing bar**: "Mowed x%" measures the meters of cutting stripes over the whole mission, excluding moves, and no longer drops back to 0 after a bypass or a resume (it used to count route edges). The bar also shows the blade rotation reported by the robot (rpm or "stopped"), the reported height (with the setpoint during an adjustment), the battery, the actual / estimated duration and a progress bar. The "Mowing in progress" page shows the same information.
- **Pivot on a slope**: at the bottom of the Jardin d'Eden, each U-turn pivot made the robot slide 20 to 45 cm downhill, hence 12 "Route deviation >30 cm" stops in 10 minutes. During a pivot and the reconvergence that follows it (until back within 15 cm of the line, 2 m at most), the tolerated deviation becomes 60 cm, with the chassis inside the safe area and outside the base zone (`PivotSlide`, same rule on the Fold, the gateway and the simulation). Beyond that, the "Slide…" stop is recovered by a back-off then a resume.
- **Pass ends**: with an outer lap, passes stop half a cut inside its track, including in the corners and lobes the lap rounds off. Pockets recovered behind no-go zones did not follow this rounding: some passes went to within 1 cm of the lap, or even beyond (`ZigzagBehindLoopTest`).


Version 0.42.0: **no more mowing stops on the obstacle in front of the base or on a transient protection** (Oct 15 tests):
- **start inside an obstacle's reserve**: the straight clearance move is tracked (only an approach toward the obstacle or a pivot inside its reserve stops it; clearance stays active until the measured position has left the reserve), and a robot that entered the reserve of an obstacle the route already bypasses backs off and resumes instead of stopping mowing (on Oct 15, two stops at 09:06 followed by a joystick move);
- **transient protection** (self-check 41 on a single report, mowing ended at 84% and robot stopped for 31 min): tracking still stops, then the mission resumes automatically if the robot clears its protection and keeps it cleared for 3 s (30 s at most, 5 times per mission, never on lock 11).
Same rules on the Fold and the gateway.

Version 0.42.1: **contact with an object under the collision lock: back-off and bypass instead of a stuck robot** (Oct 15, 11:00).
- The LUBA 2 publishes self-check 25 in the contact report, before code -1014. Tracking took it for a transient protection: no back-off, passive waiting, robot left against the post. The robot is now stopped immediately, and the contact code is awaited for 2 s: the contact triggers the back-off, the photo and the bypass. Without a contact, the pause on protection is unchanged. Same rules on the Fold and the gateway (`CollisionLatch`).
- The back-off following a contact is allowed under lock 25. Resuming the route waits for the robot to clear the lock (30 s at most).
- **Unlock** under lock 25 makes the robot back off 30 cm in a straight line along its track, blades stopped, then waits for the lock to clear. The lock after STOP (11) keeps the motionless unlock.
- Measurements of the deviation from the path in this mowing session and avenues for improving tracking: same document.

Version 0.42.2: **right-hand map buttons never hidden**. On a short screen, the protection alert, the layer bar, the mowing resume or the other bottom panels covered the vertical bar (compass, station, recenter, follow, move to point, layers) and the camera button. Bottom panels keep the full width below the bar; those reaching up to it are narrowed to its left, and the bar is drawn on top (scrollable if the screen is too short for it).

Version 0.43.0: **camera that reconnects, obstacle exclusion size chosen on the map** (Oct 15).
- **Live camera**: it stayed loading when returning to the app, on the map or in manual control. The stream was only requested at the start of the move or press; if it stopped in the meantime (obstacle photo finished, Camera page left, failure), it was never requested again. A supervisor requests it again as long as the view is wanted, or picks up an already open stream. In the background, the stream is cut, then requested again on return. A frozen frame (6 s), a robot that left the channel or a lost Agora connection lead to a redisplay, then a new token (3 times at most). Tapping the failed view restarts it ([CAMERA.md](docs/CAMERA.md#live-view-on-the-map)).
- **Obstacles**: tapping a contact, a presumed obstacle or a saved obstacle on the map opens its card. There you set the type, the object's radius and the margin around it (0 to 2 m, shortcuts 0.3 / 0.5 / 1 m). The excluded area is shown. On Oct 15, a post that was hit could only be saved with the size of an estimated contact (0.2 + 0.3 m). A saved obstacle's card also lets you delete it ([obstacles](docs/features/obstacles.md)).

Version 0.43.1: **every bumper contact is recorded on the map**, as soon as the contact code is received and whatever happens next. Before, a contact was only recorded at the end of a successful bypass. The post hit on Oct 15 at 11:00 (mission stopped without a back-off) therefore appeared nowhere and could not be saved as an obstacle. The bypass then refines that same contact: position, side, photo, same card ([DIFFICULTIES.md](docs/DIFFICULTIES.md#what-is-recorded)).

Version 0.43.2: **tracking on the robot's center of rotation** (mowing on Oct 15).
- The LUBA 2 publishes a point located 8 cm behind its center of rotation (measured over 212 pivots, identical everywhere in the zone). Each U-turn moved it by about 16 cm, which produced a false overshoot at pass ends. Tracking (Fold, gateway, move to point, simulation) now checks the center: route deviation, pass ends, pivot slide, envelope and obstacles.
- Execution bench (4 zones × 3 speeds × 4 robots): mean actual deviation reduced in 41 of the 48 cases, maximum checked deviation brought down from 36 to 24 cm at 100%, mowing 2 to 8% shorter. In the very tight curves of the outer lap, the robot cuts the corner a little more at 30–50% (up to 23 cm): see [TRACKING_EXECUTION.md](docs/TRACKING_EXECUTION.md#published-point-behind-the-centre-of-rotation-0432).

Version 0.44.0: **pivot slide map, learned during mowing** ([real mowing](docs/features/real-mowing.md#slip-map-0440)).
- No sensor needed: any movement of the robot's center during an in-place pivot is a slide. Each measured pivot (Fold or gateway) feeds a map of one-meter cells, kept from one mowing session to the next. Recent measurements weigh more.
- Tracking uses it: the pass-end pivot starts earlier (or later) by the part of the expected slide along the pass axis (15 cm at most), and the predicted pose during a pivot includes it. The 60 cm pivot tolerance does not change.
- The gateway receives the cells around the route (300 at most; field ignored by an older gateway) and sends back its measurements.
- Execution bench with the Oct 15 slope (Jardin d'Eden, 50%): mean actual deviation from 4.1 to 3.5 cm, 9 fewer pivots and 14 s saved on the second mowing session.

Version 0.44.1: **wet grass from the weather for pivot slides** ([rain and weather](docs/features/rain-and-weather.md#wet-grass-and-slips-when-pivoting-0441)).
- Wet grass index from 0 to 1, computed every hour from the garden weather (Open-Meteo): rain over the last 72 hours weighted by age, dew then drying. On Oct 15: 1 at 09:00, 0.69 at 10:37, 0.23 at 12:30.
- The slide map keeps values normalized to dry grass and rescales them to the current grass (provisional coefficient: slide ×(1 + index)). Without a garden position or recent weather: no correction.
- Index written to the log at the start and end of each mowing session and with each measured slide, to recalibrate this coefficient. Garden weather card: "Grass" line.

Version 0.44.2: **lap around a no-go zone close to the limit, chassis inside the zone whatever the margin**. On Oct 15, the Fosse with 20 cm between the robot and the edges was refused at preparation ("Route outside the safe area") while it passed at 30 cm. A no-go zone there is 67 cm from the limit: at 20 cm, its lap (center 46 cm from the no-go zone) passed 21 cm from the limit, less than the chassis half-width (26 cm), hence the robot 5 cm outside the zone. The lap was only discarded if its center left the zone (the 30 cm case). Now a border lap (limit or no-go) must keep the whole chassis inside the zone, like the navigation that revalidates the mission: otherwise it is abandoned, the outer lap runs along that side and the zigzags keep their reserve. Test: `BorderMarginChassisTest` (every reference zone from 5 to 40 cm, full Fosse mission at 20 cm).

Version 0.45.0: **decreasing-height passes for tall grass** ([mowing preparation](docs/features/mowing-preparation.md#2-task-settings)).
Task settings → Mowing: **Height passes** (1 to 3) and **First pass height**. The task is mowed several times, lower and lower, down to the cutting height: 3 passes from 70 to 40 mm give 70 → 55 → 40 mm (at least 5 mm between two passes).
- A single prepared route contains all the passes (`CutPasses.expand`): simulation, real mowing, recharges, resume, estimate and "Mowed x%" progress use it as is. Every other pass is driven in reverse: it starts where the previous one ended, without a link, and cuts the grass in the other direction.
- Each edge carries its pass height (`SimEdge.heightMm`). On a pass change, tracking stops, commands the new height and waits for it, robot stopped, as at the start. Bypasses and recharges keep the current pass height; with the gateway, each pass is a separate tracking session at its own height.
- Resuming an interrupted mowing session restarts at its pass height; the Mowing in progress page and the resume panel show "Pass 2/3 · 55 mm". Older saves are read back as a single pass, with the same fingerprint.
- Settings kept with the other task settings.

Tests: `CutPassesTest` (heights, expansion, full simulation, save, 3 passes prepared on the 7 zones of the reference map with no added link), `PassHeightRangeTest`.

Version 0.45.1: **no-go margin held during pivots, recharge after a docking still in "returning"** (Fosse mowing on Oct 15, 25 cm margin). Four bumper contacts around the no-go zone (−38.5; −4.6), all during a pivot: the chassis corners sweep 43 cm around the center, not the bumper's 34.5 cm. At a pass end (center 60.6 cm from the outline), they passed at 17.6 cm; at the entry of the no-go lap (pivot placed on the lap, center at 50.6 cm), at 7.6 cm. The robot also slid 5 to 14 cm during these pivots.
- Pass ends facing a no-go zone at 43 cm + the margin from its outline (`CoveragePlanner`).
- No-go laps joined and left at an angle (`NoGoLoopLeads`): pivot well clear (pivot radius + margin), tangent curve over 1.2 m, no sharp angle on the lap; entry and exit checked together with the lap (`LocalMowingOrder`).
- Fosse at 25 cm: 92 pivots cut into a no-go zone's margin; none remain at pass ends or at a lap entry or exit. What remains are sharp angles inside the laps (hollows of a no-go zone, points of the outer lap around a no-go zone close to the limit, 8 cm at the closest) and a blades-stopped link in a narrow passage: rounding them lost coverage (Figuier, Aire de jeux, Enfer).
- Docking: the charging contact arrived in state 14 (returning) one second before state 11; the recharge required a station state and interrupted mowing ("Robot state incompatible with the station"), even though the robot was charging, and no more resume at 90%. Docking now waits for the return to end (30 s at most, `NativeDocking.settled`); the error message states the state.
Tests: `NoGoPivotMarginTest`, `NativeDockingTest`.

Version 0.45.2: **mowing track kept on resume, layer choice kept** ([resuming a mowing session](docs/features/mowing-resume.md), [map](docs/features/map.md)).
- The robot's actual track on the map covers the whole mowing session: it is no longer cleared when an interrupted mowing session is resumed (kept in memory, otherwise read back from disk after the app is closed) and its beginning is no longer lost beyond 12,000 points. The older part is simplified to within 2 cm (a straight stripe is reduced to its ends); the last 2,000 points stay raw for back-offs and clearance moves (`MissionTrail`).
- The track is saved next to the resume point (`mission-trail-<hash>.bin`, at most every 15 s, immediately at start, resume and interruption) and cleared with it (end of stripes, **Abandon**).
- The map layer choice (Wi-Fi layer, Terrain, Slope…, heatmap hidden, layer bar collapsed, terrain shading) is kept until the next change, between two openings of the map as between two launches (`MapLayerSettings`).

Tests: `MissionTrailTest` (4 km mowing kept in full, tolerance, raw tail, storage tied to the mowing session, corrupted file), `MapLayerChoiceTest`.

Version 0.46.0: **one direction after the other in checkerboard, one side of the zone before the other** ([preparing a mowing session](docs/features/mowing-preparation.md#how-the-route-is-computed), [sweep bar](docs/path-planning/ENGINE.md#sweep-bar-and-checkerboard-by-direction--0460)).
- Checkerboard: all passes in one direction are mowed before those in the other (10 to 30 direction changes per zone before, only one now). The second direction starts from the side where the robot is.
- Cell order: a virtual bar advances across the zone; the robot mows what remains on one side before moving on, instead of leaving a stripe and coming back to it by crossing the zone. The bar is tried across and along the passes, in both directions; the tidiest order is kept if it costs no more than 2% of route, otherwise the nearest-link order is kept.
- Reference map (0.25 m, zigzag): cells left behind 44 → 10 (Figuier), 19 → 13 (Aire de jeux), 12 → 5 (Piscine), 33 → 26 (Fosse), Enfer unchanged; durations from −1.6% to +0.5%, coverage unchanged. Checkerboard: −1% to +2.5% duration (Fosse), the price of a whole direction before the other.
Tests: `LocalMowingOrderTest`, `SweepBarOrderTest`; bench `SweepBarProbeTest` (`-PsweepBarProbe=true`).

Version 0.47.0: **return to base at the low threshold and resume at the high threshold no longer stop on an incident; threshold shown next to the battery**. Test on Oct 15 (16:15:07): low threshold of 20% reached, return handed to the gateway, but the start order was lost in a 2 s Wi-Fi drop; on reconnection, the gateway had no trace of any tracking and mowing stopped, with the robot at 20% far from the base. At the high threshold, the recharge stopped on the robot's first report more than 2 s late (up to 5.2 s through the gateway) or on the slightest Wi-Fi drop, and on Oct 15 at 13:59 on state 14 still published at the charging contact (fixed in 0.45.1).
- Tracking lost by the gateway: resumed from the robot's actual position, like a route exit and without skipping any cutting (4 times at most per mowing session); base exit resent 2 times at most.
- Return route and resume link: bypass after a contact, recovery from a route exit, pause on protection and lost tracking resumed, as during mowing. Before, any incident stopped the mission.
- Recharge: brief incident tolerated for 2 min (late report, Wi-Fi drop, contact or state misread), robot stationary; departure at the high threshold awaits a fresh, nominal state in the same way. Gateway link held during charging, link keep-alive suspended during a drop, confirmation lost in the drop abandoned without failure (other writes keep the strict delay).
- Display: next to the battery, low threshold when not charging ("↓ 20%" on the map, "return at 20%" on the home screen, red at that threshold) and high threshold when charging ("↑ 90%", marker on the charge bar). Thresholds of the current mowing session, otherwise those of the next task.
Tests: `RemoteLegsLostTest`, `ChargeWatchTest`, `KeepaliveLossTest`, `BatteryThresholdTest`.

Version 0.48.0: **end of mowing without needless recharge, shortened recharge for a small remainder, track cut instead of a straight line**.
- Low threshold: the robot estimates the energy needed for the remainder (cutting, links, final return, docking); if it would reach the base with at least 10% (energy increased by 25%), it finishes mowing without going back, with the emergency return lowered to 10%. Otherwise it goes back to recharge as before.
- Recharge: departure before the high threshold as soon as the battery covers the exit, link, remainder and final return above the low threshold; a small remainder no longer waits for 80 or 90%. Same rule when a mowing session is started with a low battery.
- Model: shortest battery life and longest duration factor between the starting estimate and the current mowing session (`MowingCalibration.finishModel`, `FinishPolicy`); the simulation and the simplified estimate apply the same rule (less estimated charging time: 8,520 → 7,635 s over 1,800 m in `MowingEstimateTest`).
- Displayed threshold: "↓ 10%" during a finish below the low threshold, departure level ("↑ 45%") during a shortened recharge.
- Track: a jump of more than 3 m (robot brought back by "Recharge", mowing resumed from the base with the Fosse track) cuts the track instead of joining it with a straight line across the zones; back-offs ignore this jump.
Tests: `FinishPolicyTest`, `MissionTrailTest`, `MowingEstimateTest`, `SimulationTest`, `MowingHistoryTest`.

Version 0.48.1: **correct robot rotation on the map**. The LUBA 2 publishes a point 8 cm behind its center of rotation (`DeadReckoning.PUBLISHED_POINT_BEHIND_M`, already compensated by tracking). The silhouette was drawn on that point: during a pivot, it turned around a point 8 cm in front of its center and the rear swept as if it were skidding, with the glide between two positions also cutting the chord of the circle. It is now centered on the center of rotation (`DisplayPose.published`), which stays still during a pivot, on the full-screen map and on the reduced maps (the obstacle simulation, already centered, is unchanged). The live track of a tracking session handed to the gateway also goes through this center (it drew a small loop at every pivot). Test: `RotationCenterTest`.

Version 0.49.0: **ESP32 gateway update over Wi-Fi, even during mowing**. Gateway firmware 0.2.0: `pio run -e ota -t upload` (single-use challenge, HMAC proof of the code, image verified by MD5), new version confirmed after 60 s with Wi-Fi, otherwise automatic rollback to the previous one. New setting Service → Local gateway → **Updates during mowing** (off by default), sent to the gateway (`ota` capability, CONFIG frame 0x61): when off, it refuses an update while the robot is being driven; when on, it announces its restart (`ota_begin`), stops the robot, updates itself and reconnects to the robot, and the pilot resumes mowing on its own from its saved progress (3 attempts within 6 min, otherwise an "Automatic resume failed" alert), with no failure alert during the restart. Tests: `GatewayOtaTest`, firmware native tests; tests on the board described in `firmware/esp32-gateway/README.md`.

Version 0.49.1: **contact without stopping mowing, readable stuck screen**. Test on Oct 15 (17:30 – 17:37, Fosse flower bed): two "Back-off impossible after the contact" stops (contact just after a pivot, no straight track behind the robot), then a collision lock (self-check 25) without a contact code, awaited for 30 s, then mowing stopped; on screen, two stacked technical panels covered the whole map.
- Collision lock without a contact code: handled as a contact (back-off, lock release, estimated obstacle, bypass) instead of a 30 s pause that could not succeed.
- Back-off after a contact without a straight track: 30 cm straight line, chassis checked on the map (edges, no-go zones, known obstacles), like the unlock.
- Screen: robot stuck and mowing interrupted in a single panel ("Robot stuck against an obstacle", progress, Abandon, Clear); stop cause in one sentence in **Mowing interrupted**, technical message behind **Details**; shortened supervision warning.
Tests: `ObstacleBypassTest`, `InterruptionSummaryTest`.

Version 0.50.0: **resuming an interrupted mowing session: Unblock and Resume further on**. The **Mowing interrupted** panel offers, in addition to Resume and Abandon:
- **Unblock**: straight back-off, blades stopped, heading unchanged, 1.5 m at most, up to the first position where the robot can pivot and travel with the mowing margins (otherwise the farthest one where it can pivot). The back-off follows the actual track, otherwise the route mowed just before the stop (known from the save, even after an app restart), otherwise a free line behind the robot; edges, no-go zones and obstacles are checked at every step, with the guards of the back-off after a contact. STOP button during the back-off. The robot then stays stopped.
- **Resume further on**: distance to skip in meters of stripe (slider, ± 1 m), or a point tapped on the map. The map shows the resume point ("Resume"), the stop point, the skipped stripes in orange and the remaining stripes live. The resume starts from this point without overlap; the skipped meters are saved and shown ("12 m skipped"). The resume route is prepared once and shared by the preview, the unblock and the resume.
Tests: `ResumeOptionsTest`, `MissionCheckpointTest`.

Version 0.50.1: **gateway "offline": real cause shown**. Test on Oct 15 (18:13 – 18:37): the Wi-Fi of the Redmi placed on the robot went from −74 to −87/−89 dBm; the link dropped every 3 to 6 s ("Wi-Fi gateway silent"), then reconnection failed with "Incorrect gateway code". The code was right: the Redmi did not answer in time, and it was the ESP32, advertised on the same Wi-Fi with another code, that refused. The message now gives the failure of the saved gateway ("192.168.0.189 unreachable (timed out); other gateway 192.168.0.187: …") and points out the gateway's weak Wi-Fi (below −70 dBm) in the drop and reconnection messages. Test: `GatewaySearchTest`.

Version 0.50.2: **smooth route preview when zooming**. Pinching the route preview stuttered badly: every zoom frame recomposed the map and rebuilt all its paths (thousands of passes, union of the zones minus the no-go zones, framing). The preview camera is now handed to the map and only read at draw time; paths, areas and framing are cached, and a zoom only changes stroke widths (likewise for the preview passes on the full-screen map). The white dot of the comet that runs along the route (and its tail) keeps its on-screen size while zooming, like the start point and zone numbers. Test: `LiveGeometryTest`.

Version 0.50.3: **readable Wi-Fi heatmap**. Wi-Fi coverage went from light green (good signal) to dark olive green (weak signal): the linear red→green gradient gave a muddy hue halfway, and the −100 → −50 dBm scale put a weak Wi-Fi (−75 dBm) in the middle, with red only appearing around −95 dBm. Signals and slope now use a vivid red → orange → yellow → green palette, almost opaque so that the lawn's green no longer browns the red, and the Wi-Fi scale goes from −80 dBm (red) to −50 dBm (green), orange around −70 dBm, the level at which the gateway link becomes unstable. The legend follows. Test: `SignalSurveyTest`.

Version 0.51.0: **working hours; self-check 23 explained**. On Oct 15, the "Robot protection active" panel appeared at exactly 21:00:00 (self-check 10 → 23, robot stationary and charging): this is the forbidden time window set in the Mammotion app, which "Unlock" cannot clear. The panel is replaced by a clear message (time window of the Mammotion app, to be changed in that app, more complete than DumbyLuba's); a mowing session that meets this state stops without a waiting pause. New **working hours** (Task settings, off by default): outside the window, no mowing starts, a mowing session in progress stops and returns to the base with the blades stopped (progress kept for the resume), and a robot left outside is brought back to the base along the "Recharge" route. Tests: `WorkWindowTest`, `SelfCheckTest`, `ProtectionPauseTest`.

Version 0.51.1: **smoothed heatmap** and **DumbyLuba's working hours put forward**. Signal surveys are no longer 1 m squares: each measurement spreads its color as a circle with soft edges, neighboring measurements merge into a continuous blob and their colors blend, like a real heatmap. Nothing is extrapolated beyond about 1 m from a measurement; the image is computed off the UI thread then stretched with smoothing. Messages about the Mammotion app's time window no longer present it as "more complete": DumbyLuba's cleanly stops mowing, brings the robot back to the base and resumes at the interruption point, whereas Mammotion's only makes the robot refuse work (self-check 23); disabling it is recommended. Test: `SignalHeatTest`.

Version 0.51.2: **back to 1 m squares for the heatmap**. The merged-circles rendering of 0.51.1 was not convincing in use: surveys are shown again as 1 m cells, with the red → orange → yellow → green palette of 0.50.3. The working-hours messages of 0.51.1 are kept.

Version 0.52.0: **DDS → ZMQ perception bridge in the ultrasonic probe**. The only new route to ultrasonic distances is the official app's `setZMQEnable` debug command. Service → Tests and diagnostics → Ultrasonic sensors, during a capture: **Robot DDS → ZMQ bridge** requests the robot's IP (`todev_networkinfo_req`), enables `todev_set_dds2zmq` (`perception_post_result` → `tcp://0.0.0.0:5555`) and listens on that port with ZMTP 3.0 (built-in client, socket type matched to the robot's); the bridge is disabled when the capture stops. Messages summarized on screen, the first 20 in hexadecimal in the log (`sensor_probe_zmq_msg`). From a computer on the same network: `tools/zmq-listen.py IP`. Test on Oct 15: the robot does open a ZMQ PUB socket on its port 5555, but publishes nothing while at the base (to be redone while moving). See [sensor probe](docs/SENSORS_PROBE.md#dds--zmq-perception-bridge). Tests: `ZmtpTest`.

Version 0.53.0: **task history with replay of the actual route**. On the map, the **Tasks** button becomes **History**: it lists the latest completed tasks (mowing sessions, signal surveys, blades-stopped runs), with the current task at the top; a tap opens its details. The details show the task's map with the prepared route and every actual position received during the task, colored by activity (mowing, blades stopped, return and recharge), then the report. **Play** replays the route (×10 to ×1000, recharges twenty times faster), and the slider places the robot at any moment (time, activity, battery). Every received position is recorded, timestamped, from 8 cm of movement or 6° of rotation (and every 10 s when stopped), with the map and the prepared route at launch; resumes extend the same track. The tracks of the 40 most recent tasks are kept. Surveys and blades-stopped runs enter the history without adjusting mowing estimates or opening the end report. **Mow** reopens the already computed preview (the role of the former Tasks button). Service → **Task history** opens the same details. Tests: `TaskTrackTest`, `MowingHistoryTest`; screenshots `UiShotsHistoriqueTest` (-PuiShots).

Version 0.54.0: **Service tab reorganized and pages harmonized**. The table of contents moves to five groups ordered from everyday use to diagnostics: *Connection* (Bluetooth connection, **Wi-Fi gateway**, **Home server** — the gateway and the relay used to share a single page), *Robot* (Manual control, **Cutting height**, Camera), *Garden and history* (Task history, Obstacles, Signal surveys, Rain and weather), *Supervised tests* (Command cutoff, Navigation test, Border following, **Obstacle tests**, **Blade test**, Trial mowing) and *Diagnostics* (Bluetooth diagnostics, Telemetry, Sensors and perception, Logs, Advanced settings). The robot card opens the connection; each entry shows a short status on the right ("in progress", "to test", height, obstacles). "Blades and height" is split: the height becomes a robot setting, the stationary discs and cutting while driving become the Blade test. "Obstacles" only keeps the data (list, difficulties, photos) and opens the Obstacle simulation (back to Obstacles); Contact, Learn and Bypass move to Obstacle tests. Avoidance settings and layers are separated from the difficulties log. Wireless debugging joins Advanced settings. All test pages follow the same order: safety warning at the top, tracking, settings with the supervision checkbox last, results, notes (Bluetooth diagnostics, Navigation test, blades, obstacles, border, trial mowing, simulation put back in this order). Manual control: same page from the home screen and from Service (stopping the Mammotion task included), camera button labeled instead of a stretched icon. Me: the "Service and diagnostics" entry, a duplicate of the tab, is removed. Fix: the task track write queue was read by a coroutine launched before its initialization (possible `NullPointerException` when `RobotBle` started). No command, guard or test activation condition has changed. Screenshots: `UiShotsServiceTest`, `UiShotsEssaisTest`, `UiScreenshotTest` (-PuiShots), all passing.

Version 0.55.0: **Notifications panel reworked**. The bell now opens the list of the latest notifications in chronological order, newest at the top, grouped by day ("Today", "Yesterday", then the date): level badge, type, time, robot, reason and repeats; a tap expands the state, battery, position and recommended action. A red dot marks what is new since the last opening, and the bell's badge only lights up for those (or if notifications are blocked). The ⚙ button opens the settings: Android permission, status of each level (Critical, Warning, Info) with direct access to the Android channel, reception test and clearing the list. The log stores structured entries; the old text history is converted on first launch. Tests: `AlertJournalTest`, `NotificationDaysTest`; screenshots `UiShotsAccueilTest` (-PuiShots).

Version 0.55.1: **false "Prolonged RTK loss" alerts fixed**. The critical alert fired with the robot stationary on its base, in full FIX. Two causes: FIX was read from `pos_level = 0`, whereas the robot sends `rtk.status = 4` (FIX) with `pos_level = 1` (1,972 reports recorded on Oct 15); and monitoring ran from connection instead of during a move. FIX is now read only from `rtk.status = 4` (`Telemetry.rtkFix`, consistent with PyMammotion's `RTKStatus`), and the alert only monitors during a route, a mowing session, manual control or a test (`RtkAlertPolicy`). As long as `pos_level` stayed at 1, the same faulty reading also prevented saving the last reliable position (the map's "Last FIX", position attached to alerts) and made the command cutoff test refuse to run ("RTK FIX position required"): fixed too. The positioning badge shows Fix instead of Single. Tests: `RtkAlertPolicyTest`, `LastKnownPositionTest`, `RobotAlertsTest`.

Version 0.56.0: **more readable map and reworked Map sheet**. The **Map** button opens a sheet that groups all the map settings, applied immediately and kept: map background (metric **Grid** tied to the map, **Dots** or **Plain**, as illustrated tiles), displayed elements (zone names, scale, animation of the planned route, obstacles encountered, difficulties), signal heatmap (display, layer, layer bar, history, flat-ground reference), map source, and an illustrated legend with the map's actual symbols. Rendering reworked: no-go zones with tight, outlined hatching, passages as a dotted path, route still to do in white and already mowed in dark green stripes (tracked mowing drew the plan in orange, which was confused with the borders), blades-stopped moves (returns, links, manual accesses, move to point) as blue dots, blue destination target. Saved obstacles (object, margin, envelope), presumed obstacles, contacts and difficulties keep the same thinness when zooming. Zone names and scale bar on the full-screen map. Tests: `MapDisplayTest`; screenshots `carte-reglages`, `carte-obstacles-trajet`.

Version 0.57.0: **validated borders in border following**. After a lap, **Validate this border at X cm** records the border (zone limit or no-go) with its chosen offset, the applied offset, the date and the measured deviation, and keeps them across launches. The service map draws each border in green (validated) or red (to validate), the selected border on an orange halo, with a legend; the list shows each border's status and offset, and the "Border followed" group counts the validated borders. Choosing a validated border reuses its offset; the validation can be withdrawn. A redrawn outline (centimeter fingerprint) goes back to "to revalidate". See [DEBUG_MOWING.md](docs/DEBUG_MOWING.md#border-following). Test: `BorderValidationTest`.

Version 0.58.0: **movable and resizable camera window**. The camera thumbnail on the map and the "Robot camera" thumbnail shown on other screens (Service, Robot…) are moved by dragging and resized by pulling the handle in their corner (bottom left on the map, top right elsewhere) or by pinching with two fingers, at a 16/9 ratio. A double tap on the handle puts them back at their original place and size. Position and size are saved for each thumbnail and stay within the screen (folding, rotation); a single tap keeps its effect (restarting a failed stream) and dragging on the thumbnail no longer moves the map. See [CAMERA.md](docs/CAMERA.md#live-view-on-the-map). Tests: `CameraWindowTest`, `CameraWindowGestureTest`.

Version 0.59.0: **full review of features and tests**. Every feature was gone over case by case and exercised in JVM tests; the defects found are fixed, each with a test that failed before.
- *Resume after a recharge during mowing*: the tracking pose estimate restarts from scratch after leaving the base (calibration kept). It used to confirm a wrong heading of about 150°: pivot in the wrong direction, then a "44 cm slide in the base safety zone" stop.
- *Bumper contact under the collision lock* (self-check 25): the stop is confirmed despite the lock, which the back-off then clears; mowing no longer stops with "Robot protection active" before the back-off.
- *Move to point*: the obstacle saved on contact is placed in front of the stopped position; it could overlap the chassis and prevent any back-off.
- *Station observed while charging*: the base is only moved beyond 5 cm or 5°, and only a position received after charging starts counts. RTK noise changed the map on every report (start refused with "The route must use the connected robot's map", resume refused with "Re-prepared route differs") and, on re-docking, the approach position was taken for the station (23 cm, heading off by 50°). Map cache written off the main thread.
- *Gateway*: an impossible Bluetooth scan (Bluetooth off on the gateway) is passed on to the pilot with its reason, without falling back to direct Bluetooth (before: empty list). A refused connection (wrong code, version, too many attempts) no longer leaves "Pilot connected" displayed without a pilot.
- *Weather*: changing the garden position starts from scratch; the radar and the "rain ending" state of the old garden are no longer reused, even if the change happens during a refresh.
- *Mammotion account*: "email or password refused" and "network unavailable" instead of raw codes.
- *Accelerated simulation*: every departure and return crossed during a playback step is written to `simulation_transit` (at ×300, only the base exit and the end were).
- *Home server*: an integer too large for a float, an empty body and a non-integer version are refused with 400 "Invalid snapshot"; a database error returns 503 on every route instead of a dropped connection; a malformed `--code` no longer creates an empty database.

Tests: 307 new tests (246 JVM, 56 home server, 5 firmware). End-to-end bench for `RobotBle` (LUBA 2 robot simulated in virtual time, at the BluFi level, injection point `RobotBle.linkFactory` reserved for tests): 75 scenarios of real mowing, STOP, safety, manual control, blades, incidents and tests; `RobotBle` coverage from 2 to 80%. Account and cloud simulated locally, weather service without Internet, local notifications, foreground services (gateway, link, relay), storage, camera, simulation session, map and history. Home server: 13 → 69 tests; ESP32 firmware: 18 → 23 tests (safety stop 100% covered). Measurable coverage, Robolectric included: `-PlubaCoverage` then `:app:lubaCoverageReport` (see CONTRIBUTING).

Version 0.60.0: **local map corrections**. Map sheet → **Correct the map** opens a full-screen editor that fixes defects in the Mammotion map without modifying it: a layer saved on the phone, applied to the map throughout the app (preview, planning, simulation, local mowing, no-go checks), never sent to the robot or to the map cache. Tools on a zone or a no-go zone: **Points** (move, insert, delete), **Edge** (drawn line that replaces part of the outline), **Shape** (square, circle, triangle to add or remove, resized and rotated), **Offset** (±1 m); additions: **Drawn no-go**, **Shape no-go**, **Obstacle** (typed circle). Each correction is an independent geometric difference: list with a toggle, View, Edit, Delete (with Undo) and Restore all; holding 👁 shows the original. Enlarging a zone is allowed and flagged ("outside the Mammotion outline"), Mammotion no-go zones remain editable but cannot be deleted, and cut, crossed or holed results are refused with their reason. Base, manual accesses and heatmap stay attached to the Mammotion map (`RobotMap.mammotionShapes`); corrected zones carry a ✎. See [map.md](docs/features/map.md#correcting-the-map-local-corrections). Test: `MapCorrectionsTest` (including planning on the corrected reference map).

Version 0.60.1: **GATT errors through the gateway** (log from 2026-10-16). A keep-alive synchronization confirmed in 1.8 s by the gateway during recharge (Wi-Fi delay, fast Bluetooth) was declared a "GATT timeout" and stopped mowing: through the gateway, keep-alive writes (synchronization, reports, RSSI) now get 5 s, since the gateway itself closes its Bluetooth link after 3 s without an answer; setpoints, STOP and blades keep 1.5 s during a mission. The failure message names the write and its wait, and the gateway's tracking stops with a precise cause ("BLE interrupted:" link closed, write refused, write unconfirmed for N s, queue full) instead of "BLE interrupted or queue full". See [ANDROID_GATEWAY.md](docs/ANDROID_GATEWAY.md) and [gateway.md](docs/features/gateway.md). Tests: `KeepaliveLossTest` (delays), `GatewayLinkProblemTest`.

Version 0.61.0: **resume of any interrupted task**. The resume point, so far reserved for mowing with blades running, is saved for every tracked route: blades-stopped run, signal survey, border following and trial mowing (painted zone). After a STOP, a link loss, closing or restarting the app, the map shows the task ("Border following interrupted · 40% covered"…) and **Resume** restarts from the point reached; supervised tests are re-prepared identically (obstacles without presumed ones, painted blade zones saved, shared re-preparation `RoutePlanning.resume`). The **move to point** keeps its destination: "Move to point interrupted" offers to resume it from the robot's actual position or to abandon it. A single saved task per robot, the new one replacing the old one (flagged before departure). See [mowing-resume.md](docs/features/mowing-resume.md) and [MOWING_RESUME.md](docs/MOWING_RESUME.md). Tests: `MissionTaskResumeTest` (reference map), `PointResumeTest`, `RobotBle` benches (blades-stopped run resumed, move to point resumed and abandoned).


Version 0.62.0: **gateway loss during docking** and **readable map during an incident**. Log from Oct 16 at 16:28:54: robot in Mammotion docking in front of the base, gateway Wi-Fi at −73 dBm, 2 s of silence: the link, held during charging but not during docking, was declared lost, mowing interrupted at 60% and never restarted even though the robot had docked. Docking now holds the link (waiting up to 1 min for a fresh state during a drop) and, if it drops anyway during the recharge cycle (return, docking, charging), mowing **resumes by itself** once the robot is charging and the link is back (`DockResume`, 3 attempts within 15 min, otherwise an alert). Interface: the **Mowing interrupted** panel becomes compact (only Resume as a button, Abandon as a link, Unblock and Resume further on under "⋯"); with an incident panel, the stopped mowing bar (duplicate progress) and the layer bar are hidden; the **travel speed** slider leaves the map for the mowing details; the mowing bar shows **Recharge n/total**. See [mowing-resume.md](docs/features/mowing-resume.md), [real-mowing.md](docs/features/real-mowing.md) and [MOWING_RESUME.md](docs/MOWING_RESUME.md). Tests: `DockResumeTest`, `MowingLiveStatsTest`.

Version 0.63.0: **frontal border test** (Service → Obstacle tests → Border). The robot overshot at pass ends: the recorded outline is the side of the chassis, but it is the front that faces the limit at a pass end. The planner already stops passes further away than the lap (bumper 16 cm from the outline with the 5 cm margin); the test measures what happens on the ground. Choice of an outer border or a no-go zone, positioning facing the point nearest the robot, slow advance up to the point where passes stop, visual check ("Pass end OK" / "Too far"), then advance until bumper contact, the reported edge or the bumper 15 cm beyond the outline. Summary: bumper measured at the pass end, position of the observed edge relative to the outline, actual reserve of the bumper and of the corners when pivoting. No obstacle is created on contact. See [obstacles.md](docs/features/obstacles.md#frontal-border-test-0630). Tests: `BorderFrontalTest` (including pass end identical to `CoveragePlanner`), `BorderFrontalBenchTest` (simulated robot: pass end, wall contact, no edge, STOP during positioning).

Version 0.64.0: **map rendering inspired by the Mammotion app**. Light gray background, pale green flat zones surrounded by a green outline (drawn after all the fills: a shared limit stays a sharp line), flat ochre no-go zones without hatching or edging, passages as a gray band dotted with white, no more shadows or gradients. Passes and border laps in white; border laps (preview, mowing map, live map) are drawn on a lighter band than the passes, so the margin kept along the outer limits and around no-go zones reads as a light edging. **Base safety zone** drawn: gray disc edged in white with the radius actually excluded from routes (planner unchanged, ≈ 1.05 m for a 1.5 m approach), as soon as the docking axis is known; station marked by a round badge with a lightning bolt when it is smaller than 20 dp on screen. Map sheet legend updated (safety zone added). The history keeps orange for the planned route. No margin, distance or planning rule changed. See [map.md](docs/features/map.md#reading-the-map). Screenshots: `UiShotsMapFxTest` (base up close and from afar, dark theme).

Version 0.64.1: **GitHub publication preparation, second pass**. The Mammotion product photos on the home screen and the Service tab are looked up by name: absent from the public repository (Mammotion's rights), they give way to the project's illustration without breaking the build, and the model name is still shown (`RobotModelImageTest`). Documentation screenshots show the illustration. No mowing, route or safety behavior changed.

Version 0.64.2: **resuming a mowing session after re-docking**. On return to the base, the station observed while charging (RTK noise, docking axis taken during the final approach) replaced the transmitted base from a 5 cm or 5° difference: the re-prepared route changed and the resume was refused ("Re-prepared route differs" or "Link inaccessible"), for example for a mowing session interrupted by the end of the working hours. The save now keeps the base from the start, and the resume reuses it as long as the station has not moved by more than 25 cm or turned by more than 15°; beyond that, the resume is still refused. Older saves resume on the current base, as before. The resume bench goes through the app's path (`RoutePlanning.resume`), which removes a flaky test (`RobotBleIncidentsTest`). Tests: `MissionResumeBaseTest`, "station re-observed on re-docking" scenario. See [mowing resume](docs/features/mowing-resume.md). No margin, distance or planning rule changed.

Version 0.64.3: **documentation ready for publication**. The production engine is described in a single document, [ENGINE.md](docs/path-planning/ENGINE.md): single engine, continuous mowing, nearest start, sweep bar. Development reports (audits, plans, measurement campaigns) are grouped outside the public documentation. Weather requests identify themselves as "DumbyLuba". Documentation screenshots are regenerated from the current version. No mowing, route or safety behavior changed.

Version 0.65.0: **English project, bilingual app**. The interface is in English by default and in French when the
phone language is French: every user-facing text, including messages built outside the UI (planner refusals,
tracking stops, gateway errors, notifications), goes through `tr("English", "Français")` (`fr.luba.poc.i18n`), and
numbers and dates follow the same language (`I18n.locale`). The 664 robot error codes carry English and French labels
and advice (upstream PyMammotion English texts). Texts matched by the code (refusal prefixes, interruption reasons,
saved obstacle kinds) are recognized in both languages, so data saved in French keeps working; values stored or sent
between phones keep their original form and are translated when displayed. Code comments, test names, documentation,
firmware, home server (bilingual web page) and tools are in English; documentation pages, feature pages, screenshots
and 3D-printed part files have English names. Unit tests run in French (`dumbyluba.lang=fr`), documentation
screenshots in English; `-PtestLang=en` runs the suite in English. No mowing, route or safety behavior changed.

Version 0.65.1: **interface wording polish**. An unknown gateway Wi-Fi signal (Android reports -127 dBm) is no longer
shown as a measurement, and an unknown gateway battery reads "unknown" instead of "unknown · on battery". Plurals
follow the interface language ("0 incidents" in English, "0 incident" in French). Shorter English labels: "Outer
margin", "Edge margin" ("10 cm from the edge"), "Cutting passes", "Blade status" ("not reported yet" until the robot
reports it). The rain sensor line no longer shows an internal protocol name. "Position published by the robot" no
longer repeats "(robot)". English texts use US spelling throughout. Tests: `FormatPluralTest`,
`GatewayHealthDisplayTest`.

Version 0.65.2: **documentation audited against the code**. Every feature page, technical document, README and index
was checked against the current app: outdated labels, menu paths, values and behaviors corrected, missing features
added with their controls, ranges, defaults and safeguards (for example following the robot on the map, the Local
mowing sheet, the correction editor details, the Language section, the relay and home-server limits, the ESP32 web
pages), and historical documents marked as such. App fixes found during the audit: an unknown Wi-Fi signal (-127 dBm)
is ignored everywhere, including robot telemetry and signal surveys; the Me note lists what the Mammotion account adds;
the collision message points to Service → Obstacle tests; relay storage errors are bilingual; the report period row
mentions the 200 ms rate during routes and tests; the mount cap part file is named `04_mount_cap.stl`. A timing-sensitive
back-off test now waits for the stop instead of a fixed delay.

Version 0.66.0: **language choice in the app**. Me → App → Language offers System / English / Français. "System"
(the default) keeps following the phone language; English or Français applies to the whole app, including
notifications and messages built by background services, whatever the phone language. The choice is stored in the app
preferences and loaded when the process starts; changing it rebuilds the screen at once, keeping a mission in progress
and the robot link.

Version 0.66.1: **GitHub release packaging**. The release variant gets its own permanent identifier,
`io.github.cleborgne_pro.dumbyluba`, and is signed with the project release key: the published APK installs next to
the builds made from source (debug and `fold`, `fr.luba.poc`), which keep their data. Each release provides the signed
APK, the ESP32 gateway firmware for Wi-Fi updates, a full image for the first USB install, `release.json` and
`SHA256SUMS`. The README explains how to install from GitHub or with Obtainium.

Version 1.0.0: **first public release** on GitHub, published as a single commit. Same app as 0.66.1: the signed APK
(`io.github.cleborgne_pro.dumbyluba`) installs next to the builds made from source, and the release also provides
the ESP32 gateway firmware for Wi-Fi updates, a full image for the first USB install, `release.json` and `SHA256SUMS`.
The project is still tested on a single LUBA 2 AWD: see the project status in the README.

Version 1.0.1: **real robot photos back** in the published app and the public repository. The Mammotion product
photos of the five named models (LUBA AWD, LUBA 2 AWD, LUBA 3 AWD, LUBA mini AWD, LUBA mini 2 AWD) are shown again on
the home screen and at the top of the Service tab of the GitHub APK, instead of the project illustration, and the
documentation screenshots show them. They remain Mammotion's property (THIRD_PARTY.md) and stay until a removal
request; the illustration is still used for unknown models and would replace the photos if they were removed.

Version 1.1.0: **every Mammotion mower recognized, read-only mode for the models that are not validated**. The scan
(direct Bluetooth, Android gateway) and the Mammotion account now list every Mammotion mower (`Luba…`, `Yuka…`,
`Ezy-…`, `Kumar…`, `Maston…`; pool cleaners and RTK stations excluded), and the Yuka family is recognized. Only the
LUBA 2 AWD (`Luba-VS…`) is validated for control: any other model connects in **read-only mode**. A last barrier in
the Bluetooth send (`ReadOnlyPolicy`) lets through only an explicit list of read and stop commands (zero speed,
blades off, telemetry, map, error and self-check queries, camera) and drops everything else, logged as
`read_only_refused`; routes, autonomous tracking (also refused by the Android gateway for a known name that is not
validated), the native return and the firmware update through the account are refused before they start, and the Service tab shows a *Read-only mode* note under the robot card. The existing `Luba-VS` checks of the
tests and mowing now share `ModelSupport`. New page [supported models](docs/features/supported-models.md) with the
compatibility table, a *Model compatibility report* issue form, and README, CONTRIBUTING and legal mentions updated
(Mammotion, LUBA and Yuka trademarks, independent project). The ESP32 gateway firmware is unchanged and still lists
only `Luba…` names.

Version 1.1.1 (162): **map read by itself when the connected robot has none**. After a new installation (GitHub APK
next to the development build) or a cleared cache, the robot connected through Bluetooth or the gateway had no map:
the Mammotion account map, read successfully, stayed hidden because the account map is only shown without a robot
link, and the map remained empty. Once telemetry is received, a robot without any known map now has its map read over
BLE automatically, once per connection (`map_auto_read` event), silently skipped while a route, a mission, manual
control or a test is running; *Read the robot map* stays available.

Version 1.1.2 (163): **robot map read from the pilot through the gateway, from the empty map**. With the pilot
connected through the gateway and no map on the phone, the map stayed empty and the Bluetooth reading was only in
the *Map → Map source* sheet. An empty map now shows a *No map on this phone* panel with **Read via the gateway**
(the gateway reads the map over Bluetooth and relays it to the pilot), or **Read the robot map** in direct
Bluetooth, and **Account map**, with the reading progress; the home screen offers the same action under *MY MAP*.
The reading is refused while a route, a mission, manual control, a test or a simulation is running.

Version 1.1.3 (164): **camera and cloud kept working when the Mammotion session is revoked**. Signing in with the
same account elsewhere (the published build and the Fold build installed side by side, or the Mammotion app)
revokes the session and its refresh token: the next video token request was refused, the app signed the account out
and the camera showed "Sign in to your Mammotion account (Me tab)". When the refresh is refused, the app now signs
in again by itself with the saved credentials and replays the request; it still asks to sign in after an explicit
sign-out, without saved credentials or if they are refused, and keeps the session on a network failure.

Version 1.1.4 (165): **back-off after a contact kept on its line, resume next to a border**. On Oct 19 in Fosse, a
wheel slipped during the 80 cm back-off after a bumper contact: the robot turned from 90° to 55°, drifted 14 cm
sideways towards the border and the mowing stopped ("Back-off deviation >12 cm"); "Resume" was then refused
("Link unreachable: Fosse → Fosse") because the robot's chassis overlapped the border. The back-off now holds its
heading: beyond 8° of error, the robot pivots in place back towards its line, then reverses again. A deviation that
still exceeds 12 cm no longer stops the mowing: the robot is brought back like after a trajectory exit. A robot
whose chassis overlaps a border can leave straight ahead when this only moves it away from the border (start,
resume, Fold and gateway tracking).

Version 1.1.5 (166): **automatic resume next to a border after a pivot**. On Oct 19 at 14:50 in Fosse, the robot
published the collision lock (state 20, protection 25) on a single report during a 150° pivot at the end of a pass,
which had slid it 24 cm towards the border; no contact code followed and the protection cleared after 3 s. The
automatic resume then stopped the mowing with "Back-off impossible: chassis outside the zone along the whole trail
within 100 cm behind the robot": after the pivot, the travelled trail was ahead of the robot, and the straight escape
ahead added in 1.1.4 was only used by the manual "Resume" (which did leave from the same pose with a 30 cm escape).
The automatic resume after a trajectory exit or a protection (`DriftRecovery`, Fold, and the obstacle simulation)
now falls back on that straight escape ahead when no back-off along the trail brings the chassis back inside; the
link must start with the escape, which is only accepted if it moves the chassis away from the border.

Version 1.2.0 (167): **route tracking quality in the task history**, to validate autonomous tracking by the gateway on
the robot. Each task records how its route was tracked (pilot phone over direct Bluetooth, pilot phone through the
gateway relay, or gateway on the robot) at the start and at each resume, and how many route trackings were handed to
the gateway. The task detail gets a **Route tracking** section: deviation of the positions recorded with the blades
running from the cutting stripes prepared at start (median, 95 %, max), positions beyond the 30 cm tracking limit,
and holes of more than 15 s in the received positions (Wi-Fi or link lost). A mowing tracked by the gateway can thus
be compared with the same zone tracked from the Fold. Simulated reference mowing: median 1 cm, 95 % 12 cm, max 29 cm.
See [mowing history](docs/features/mowing-history.md#route-tracking-quality-since-120) and
[autonomous gateway](docs/AUTONOMOUS_GATEWAY.md#to-validate-on-the-robot).

Version 1.3.0 (168): **gateway fallen off the robot detected, robot stopped, alert with the phone's position**. During
autonomous tracking, the gateway reads its Bluetooth signal to the robot every second. Lying on the robot it is strong
and steady (−24 dBm); fallen on the lawn it fades as the robot drives away. Three readings 15 dB below the learned
level with the robot at least 1.5 m from where the signal was last normal stop the robot (blades OFF, zero speed),
before it comes back over the phone with its blades. The pilot raises a critical **Gateway fell off the robot** alert
with the position where the phone most likely lies and shows a **Gateway** marker on the map. A Bluetooth loss
while the signal was already falling gives the same alert marked "probably". The usual level is only learned while
the robot drives 3 m with a steady signal of −50 dBm or better, so a phone left on the ground on purpose is never
taken for a fall. See [gateway](docs/features/gateway.md#autonomous-tracking-android-and-esp32-gateways) and
[technical detail](docs/AUTONOMOUS_GATEWAY.md#gateway-fallen-off-the-robot-130).

Version 1.4.0 (169): **zones recorded by driving, beyond the Mammotion map**. Manual control → **Record by driving** (also Map
sheet → *Local corrections*): the robot is driven with the joysticks along a new **zone**, **passage** or **no-go
zone**, like in the Mammotion app, with the trace drawn on a map above the joysticks (RTK FIX positions of the centre
only, 200 ms reports, pause, erase the last meter, closing within 1 m of the start). Nothing is written to the robot:
the shape is saved as a local correction (`zone` and `passage` types in `map-corrections.json`) and joins the single
map used everywhere, so a **DumbyLuba zone** is chosen, previewed, simulated, mowed and resumed like a Mammotion zone,
and a **DumbyLuba passage** connects zones for every move (links, return to base, move to a point). A recorded zone is
the centre trace grown by half the chassis width (outer side of the chassis, like a Mammotion boundary), a no-go the
trace shrunk by half the width; an outline overlapping a zone becomes either a new zone (outside part only) or an
enlargement of that zone; an unreachable zone, passage ends outside the zones and straight joins without FIX are
flagged. On the map, a DumbyLuba zone has a dashed outline and "· DL" after its name, a DumbyLuba passage a green
band, and every surface beyond the Mammotion boundaries (DumbyLuba zones, enlargements) is hatched in orange; the
task settings recall the area concerned before each mowing, mowed under the user's responsibility. See
[recording by driving](docs/features/manual-control.md#recording-a-zone-a-passage-or-a-no-go-zone-by-driving) and
[Mammotion zones and DumbyLuba zones](docs/features/map.md#mammotion-zones-and-dumbyluba-zones).

Version 1.5.0 (170): **move to a point beyond the mapped zones**. The robot and the destination of a move to a point
may now lie outside the zones: a robot left at the edge or outside of the map (after a recording by driving, for
example) or a destination tapped beyond a boundary or along it, inside the 50 cm reserve, used to be refused ("Place
the robot inside a mapped zone", "Choose a point inside a mapped zone", "Robot outside the navigable surface",
"Destination too close to a limit or an exclusion"). The part outside the zones is a straight section from the nearest
point of the navigable surface (at most 30 m without a map per move, kept away from the no-go zones and saved
obstacles), drawn in orange dots over the route; the panel gives its length with a warning (no border check, wall,
pool or slope unknown there) and requires a second box, **I have checked that the dotted section is clear and safe**;
the start raises the **Move beyond the mapped zones** notification. The section opens a ±0.9 m corridor in the surface
of the planner, so the footprint checks, the tracking from the Fold or by the gateway, the recoveries and the path
recomputed after a contact work there unchanged. The map route test and the obstacle tests keep the strict rule. See
[beyond the mapped zones](docs/features/station-and-moves.md#beyond-the-mapped-zones).

Version 1.5.1 (171): **moves leave the base in a straight line first**. A move to a point started with the robot on
its base turned on the spot right away, next to the station. Every move (move to a point and its resume, navigation
test, cutting test while moving) started on the base or inside its safety zone now first leaves in a slow straight
line to the link point in front of the base, with the same exit as mowing routes (shared `straightDockExit`: 10 cm
corridor, heading checked at rest, 60 s, charging contact released; run by the gateway when it is on the robot), then
follows a path computed from that link point. The preview draws the exit and the panel recalls it. Paths of moves go
around the base safety zone and take the manual accesses into account; a destination inside the safety zone is
refused, as are the obstacle bypass and the frontal border test started on the base. See
[leaving the base first](docs/features/station-and-moves.md#leaving-the-base-first).

Version 1.5.2 (172): **unlocking a robot stopped beyond the mapped zones**. After a move to a point beyond the map,
the robot published self-check 25 and stayed stuck: **Clear** (30 cm back-off) was always refused, because the back-off
was checked against the zone borders only and ignored the trace of the move. The trace of a move to a point is now
used, and its last 3 m driven outside the zones open a ±0.9 m corridor for the back-off (no-go zones and obstacles
kept, borders unchanged inside the zones); the back-off after a bumper contact during the move uses the same corridor.
Without a trace beyond the map, the refusal says so. See [collision lock](docs/features/safety.md#collision-lock-self-check-25).

Version 1.6.0 (173): **easier gateway setup**. The pilot page lists the gateways announced on the Wi-Fi by phone
model (group *Gateways on this Wi-Fi*; Android gateways now announce themselves as "DumbyLuba passerelle · *model*",
the ESP32 is shown as "ESP32"), and a tap fills the address. The code typed on the pilot is kept apart from the code
this phone shows as a gateway (a single code used to serve both, so typing another gateway's code replaced it; a
pilot's code is carried over once). In direct Bluetooth, a gateway found on the Wi-Fi now comes with a **Use this
gateway** button that switches to control via that gateway. The gateway's **Battery** button asks Android directly for
the exemption. The Android gateway announces its app version on connection: the pilot shows "gateway 1.6.0 · this
phone 1.6.0" and advises the same version on both phones, and a protocol mismatch names both versions. Development
tools are hidden until they can work (wireless debugging group only once the adb permission is granted, no adb command
under "Keep this phone silent"), and the last device names of the development setup ("Fold", "Redmi") are gone from
the interface. The documented setup drops the robot selection on the gateway phone: the robot chosen from the pilot is
held and remembered by the gateway. See [gateway](docs/features/gateway.md#setup-with-two-android-phones).

Version 1.7.0 (174): **gateway pairing by QR code and a home screen for the gateway phone**. The phone mounted on the
robot now opens on **Gateway on the robot** instead of the map: the pairing QR code with its code and Wi-Fi address
(replaced by "Pilot connected" once a pilot is there), the robot held and the pilot, and what this phone still needs
(Bluetooth, Wi-Fi, battery exemption, "Do not disturb"), each with a **Fix** action opening the right Android screen,
plus a placement tip and **Gateway settings**. On the pilot, **Scan the gateway QR code** (Service → Wi-Fi gateway,
CameraX preview and ZXing decoding on the phone) fills the address, port and code and tests the connection at once;
the robot then connects through the gateway on its own. The QR code is a `dumbyluba://pair` link: opened from another
app, it asks **Use this gateway?** and changes nothing before confirmation (robot disconnected). The gateway page can
also show the QR code. New permission: camera (optional, the code can still be typed). See
[pairing QR code](docs/features/gateway.md#pairing-qr-code) and
[gateway home screen](docs/features/gateway.md#gateway-phone-home-screen).

Version 1.8.0 (175): **Service → Check the setup**. A new page checks, link by link, the chain from this phone to the
robot for its role and offers the fix of each point: as a pilot, this phone's Wi-Fi, the gateways announced, the
connection to the gateway (code, answer time), the versions of both phones, the gateway phone's health, the robot seen
by the gateway's Bluetooth (a search asked without opening the robot link, or the live link when the robot is already
connected), the robot link, the **placement of the gateway** on the robot from its Bluetooth signal (−50 dBm or better
expected), the **Wi-Fi at the base** while charging and the command cutoff test; in direct Bluetooth, the permission,
the robot in range and the advice to use a gateway; on the gateway phone, its service, Bluetooth, Wi-Fi, battery
exemption, "Do not disturb", the robot held and the pilot. A robot that is not found is now named with the likely
cause ("Luba-VS… does not advertise: … connected to the Mammotion app, another phone or a gateway"), also at the end
of a search. New page [getting started and setup check](docs/features/getting-started.md).

Version 1.9.0 (176): **first-launch assistant and "Before the first mowing"**. A fresh installation opens, after the
intro, on **Welcome to DumbyLuba**: "I control the robot with this phone" (Bluetooth and notifications asked
together, then **Scan the gateway QR code** with the connection tested at once, or direct Bluetooth for now, then
**Check the setup**), "This phone goes on the robot" (permissions, gateway started, battery exemption and "Do not
disturb", then its QR code), "Just a test next to the robot" (permissions, automatic connection) or "Explore without a
robot" (demo map); every page can be skipped. The home screen of the pilot then shows **Before the first mowing**, the
six steps of the quick start with their progress (robot connected, setup checked, map read, command cutoff tested,
manual control, route followed with blades stopped), each opening its page, until all are done or the list is hidden.
Installations updated from an older version see neither. See
[getting started](docs/features/getting-started.md#first-launch-assistant).

Version 1.10.0 (177): **two roles instead of three**. Service → Wi-Fi gateway now offers **Pilot** or **Gateway**: the
gateway is an option of piloting rather than a role of its own. In Pilot, group *Gateway on the robot* says "No gateway
paired: direct Bluetooth…" until one is paired (QR code, or **Find and test** succeeding, which turns it on), then
offers **Go through the gateway** (off: direct Bluetooth only, the pairing kept) and **Forget this gateway**. Leaving
Gateway for Pilot goes through the paired gateway if there is one. Behaviour is unchanged: "Direct Bluetooth" and
"Control via the gateway" are still the two states of a pilot, with the same direct Bluetooth fallback while the
gateway does not answer. The Service hub shows "pilot · direct", "pilot · gateway" or "gateway". See
[roles](docs/features/gateway.md#roles).

Version 1.11.0 (178): **self-check 25 ignored beyond the mapped zones**. Driven beyond its zones, the robot publishes
self-check 25 without any contact, which stopped the move to a point and then refused the joystick. For the blade-OFF
moves (joystick, move to a point tracked from the Fold or by the gateway), 25 is ignored while the robot stands beyond
the zones (or less than 35 cm inside them) with bumper and lift clear; the "Robot stuck" panel gives way to a note. A
real contact (bumper, code -1014) is still handled; inside the zones and while mowing, 25 stays the collision lock.
See [self-check 25 beyond the mapped zones](docs/features/safety.md#self-check-25-beyond-the-mapped-zones-version-1110).

Version 1.12.0 (179): **record by driving on its own page, redesigned joysticks**. Recording a zone, a passage or a
no-go zone by driving leaves the manual control page for a dedicated page laid out for a folded Fold: the map fills the
screen, zoomed in and centred on the robot, which it follows (heading up on demand, zoom, dragging suspends the
following), the live camera at the top and the joysticks at the bottom with the recording bar (start, pause, erase 1 m,
finish); the result is framed on the map and reviewed in the bottom panel. Opened from manual control or from the map
sheet. The joysticks become single-axis capsules captured anywhere on the pad, with a progressive response beyond the
dead zone (half travel ≈ 26 % of the maximum speed instead of 50 %), haptic notches at each third of the travel and at
the end stop, a knob springing back to the centre, the live output under each pad and a round STOP between them. The
robot guards are unchanged. See [recording by driving](docs/features/manual-control.md#recording-a-zone-a-passage-or-a-no-go-zone-by-driving)
and [joysticks](docs/features/manual-control.md#joysticks-version-1120).

Version 1.12.1 (180): **map of a Luba 2 AWD X (Luba-VP) read to the end**. Its map carries, besides zones, no-go zones
and passages, rectangles of type 25 (vision zones, PyMammotion `VISUAL_SAFETY_ZONE`; 26 is their obstacle sibling):
the reading received all 22 elements in 8 s, then waited for the 60 s timeout ("unsupported types"), was never cached
and started again at each connection, cloud reading included (issue DumbyLuba#1). Types 25 and 26 are now recognized:
the map is complete and cached, the vision zones are drawn like obstacles and avoided by the moves; their meaning is
not confirmed, so the mowing computation stays refused on such a map. Cloud failures now show the MQTT reason
(disconnection, full queue) instead of `IllegalStateException`.

Version 1.13.0 (181): **cutting heights by model, H versions included**. The "H" versions of the LUBA (high cut) go
up to 100 mm: the heights offered and accepted now follow the connected model, 25–70 mm on a LUBA 2 or LUBA 3,
55–100 mm on their H version, 30–70 mm on a LUBA 1 (60–100 mm H), 20–65 mm on a LUBA mini (55–100 mm H). At
connection the app asks the robot for its internal model code (`device_product_type_info`, read-only), the only way
to tell an H version apart (same Bluetooth name and product key), and remembers it per robot; a reported height above
the standard maximum also identifies it. Height sliders, shortcuts, round trip and full travel, height passes, blade
test, walk and routes use that range; the protocol accepts 20–100 mm. Not verified on an H robot yet. See
[cutting heights by model](docs/features/supported-models.md#cutting-heights-by-model-version-1130). The map screen was
brought back under the Dalvik register limit checked before installing (225 to 221), which refused the first 1.13.0
build.

Version 1.14.0 (182): **border types**. Each portion of a zone or no-go boundary can be marked Open lawn, Curb, Wall or Danger
from Map sheet → Local corrections → **Border types**: tap a boundary, tap the other end (shorter part, or **Other
side**) or take the **Whole boundary**, choose the type and validate; a coloured portion tapped can be retyped or
deleted (with Undo). Portions are drawn in the colour of their type over the outlines on every map (route preview
included), kept on the phone (`border-types.json`) and reprojected onto a redrawn boundary within 30 cm, otherwise
listed "to review". No effect on the route computation yet: this is the base of the border strategies. See
[border types](docs/features/map.md#border-types).

**New versions detected in the app**. The published app reads the `release.json` file of the latest
GitHub release (no account, no API call), at most once a day when it comes to the foreground or on demand from Me → About →
**Updates**, and compares its `versionCode` with the installed one. A newer version shows "Version X.Y.Z available ·
open the release" and a green dot on the Me tab; touching the row opens the release page in the browser. Nothing is
downloaded or installed by the app. **Check automatically** (on by default) turns the daily check off. Builds made
from source (`fr.luba.poc`) never check by themselves. On the pilot, Gateway health also asks to update the gateway
phone when it runs an older version than the latest release. See
[new versions](docs/features/interface.md#new-versions).

**Maintenance over Bluetooth and robot perception map**. Service → Robot → **Maintenance** shows the
counters the robot sends over Bluetooth, now requested on every connection without a Mammotion account: distance,
working time, battery cycles and blade hours. **Blades replaced** notes the change on the phone (nothing is sent to the robot,
its counter is not reset); once the chosen interval (100 h of rotation by default, 20 to 300 h) is reached, the
**Blades to replace** alert is raised. The local perception map the robot pushes by itself when it navigates on its
own (seen at the start of the official return to base: a 61 × 31 WebP image, uniformly black) is decoded, shown in
Service → Diagnostics → Sensors and perception and written to the log (`perception_map`). Logs of 2026-10-18 to
2026-10-20 also show that the robot keeps publishing its reports at 1 Hz even when 200 ms is requested, and sends
neither the fast tunnels, nor motion acknowledgements, nor ultrasonic states over Bluetooth: documented in
[sensors probe](docs/SENSORS_PROBE.md#logs-of-2026-10-18-to-2026-10-20-fold-19648-frames-received) and
[protocol](docs/MAMMOTION_PROTOCOL.md#synchronization-and-telemetry). See [maintenance](docs/features/maintenance.md).

**Real coverage**. What a mowing actually mowed is measured from its track: the cutting width (40 cm) swept around the
positions recorded with the blades running, on a 10 cm grid limited to the task zones minus the no-go zones (the
planner's `RasterCoverage` grid), two positions being joined only within the same piece of track. A new **Real
coverage** map layer (on by default, layer bar and Map sheet) draws it over the planned stripes during the mowing,
refreshed every 2 s, then keeps the last mowing shown with its **gaps** in orange (unmowed portions of 0.25 m² or
more, wider than about 30 cm), restored at launch. The mowing bar shows "Covered x %". The task detail gets a **Real
coverage** section (share of each zone, area mowed twice, gaps) and a toggle on the replay map. The gaps are
polygons that the planner takes as a target like a painted area (`CoverageMap.gapArea` → `PaintedZone.prepare`); the
track context now records the task zones. See [real coverage](docs/features/mowing-history.md#real-coverage) and
[REAL_COVERAGE.md](docs/REAL_COVERAGE.md).

**Map screen well under the Dalvik register limit**. `MapScreen` was a single Compose method of about 1,400 lines whose
states and blocks all counted in one method's registers: 222 registers measured on the Fold APK, with 224 as the
refusal threshold of `checkFoldDexRegisters` (above 256, D8 miscompiled it and the map crashed on opening). Its states
are now grouped in a few holders, its parameters are passed to the body as one object (`MapScreenArgs` →
`MapScreenContent`), and the canvas, the header, the side bar, the panels, the sheets and the task pages are named
composables reading those holders. `MapScreenContent` uses 136 registers. No change of behaviour or display: same
states, same saved subset across a configuration change, same screenshots. See
[map code structure](docs/features/map.md#code-structure-and-dalvik-register-limit).

**Sync with the Mammotion app**. Map sheet → *Local corrections* → **Sync with the Mammotion app**: a dedicated page
lists the differences between the corrected map and the Mammotion map stored in the robot (DumbyLuba zones, passages
and no-go zones to create, corrected Mammotion zones and no-go zones to replace), each one with a tick to leave it
out, its distance and duration, and why it cannot be driven when that is the case. It warns that the robot has to
move: the robot only stores what it records while it drives, so for each chosen element it drives on its own, blades
stopped, to the outline, then along it while it records it (APK `startDrawBorder` / `endDrawBorder`; centre half a
chassis width plus 15 cm inside a zone, as far outside a no-go zone). The new element is recognised in the map read
again, a replaced element is deleted only afterwards (elements the robot removes with it are recorded again), and the
corrections the robot then holds leave the phone. Live state on the page: phase, share of the outline recorded,
trail, element states, STOP (recording abandoned, nothing saved). The outline is driven in a new recording mode of the
tracking: no manual mode (it would end the recording), no recovery or bypass (a detour would be drawn into the
element). LUBA 2 only: the read-only barrier now refuses the map writing commands to the other models (it let every
map data command through). Not yet tried on the robot. See [Sync with the Mammotion app](docs/features/map-sync.md).

**Local mode (without Mammotion account)**. Me → **Local mode (without Mammotion account)**: the app sends no request
to the Mammotion cloud (sign-in, robot list, account reading, camera token, native return through the account and
firmware update are refused with "Local mode: Mammotion account not used (Me tab)") and the account entries disappear:
profile card and account map in Me, "Read the map via the Mammotion account" on Home, **Account map** on the empty map
and in the Map sheet, **Camera** in Service, the live camera button and view. The obstacle photo is treated as disabled
(the robot no longer waits for it after the back-off; the encounter is notified "local mode, no photo"). Entering it
deletes the session but keeps the saved credentials; it is refused while a native return or a firmware update is
followed. Map, planning, mowing, return to base over Bluetooth, maintenance and alerts are unchanged. Fix, with or
without the local mode: before the robot link, an empty account map (no account, map not read yet) no longer hides the
cached Bluetooth map and the last known position; the account map is shown only once it has content. See
[Mammotion account](docs/features/mammotion-account.md#local-mode-without-account).

**Sync with the Mammotion app checked end to end**. The simulated robot of the test bench now serves its map over BLE,
records its own positions between "start drawing" and "end drawing" (states 31/32/34), leaves the recording if it
receives the manual mode, saves, cancels and deletes elements (with the no-go zones attached to a deleted zone): the
real `RobotBle` drives it through whole syncs, including from the charging station. The bench found and the sync now
fixes: moves started before the robot was READY again after the previous one (refused), and a wait for READY that would
have refused to leave the charging station (state 15, now accepted as by a move to a point); arrival facing the boundary of a no-go zone (nose inside it: move
refused) — the robot now stops 40 cm (then 25 cm) away and joins the outline in a straight line at a shallow angle,
before recording; corners pivoted in place where the envelope leaves the safe surface — corners rounded to the pivot
radius like the border laps, tight curves turned into chords the tracking pivots at; a margin of 8 cm too thin for the
check after a pivot — 15 cm now; outlines allowed inside the station safety zone where the moves refuse to go. Also:
recording speed capped at about 0.19 m/s, explicit save of the mapping (`todev_save_task`, APK `saveTask`) when the
element is missing after the end of the recording, then one more reading.

**Anonymized log exports**. Export all (ZIP), JSONL log and the ZIP exports of the test pages now remove
personal data before writing, so that the file can be attached to a public ticket as is (GitHub issue #1): robot
names (model prefix kept, stable pseudonym per export), RTK base number, latitude/longitude, Wi-Fi names and
passwords, IP and MAC addresses, mobile network data (IMEI, IMSI, ICCID, APN), device keys and ids, e-mails, tokens,
names of the other Bluetooth devices of the phone; received raw BLE frames and raw ZMQ messages are removed (their
decoded form stays), obstacle photos are left out, `ANONYMIZED.json` lists the replacements. Map and positions stay in
the robot's local frame. **Raw archive (not anonymized, with photos)** on the Logs page keeps the previous export. See
[Anonymized export](docs/features/logs-and-data.md#anonymized-export).

**Full journal of each mowing session**. Each task of the history now carries a list of **typed, timestamped events**
(start, resume, return to base, recharge, obstacle, bumper contact, obstacle bypassed, blockage, lift, robot error,
STOP, link lost / restored, end), with the robot position, the battery and a few raw values, shown in the new **Task
journal** section of the task detail. Each recorded position also keeps the last speed command written by the phone,
the speed measured between positions, the RTK status, the satellites and the link state (track format 2; format 1
tracks stay readable). Size stays bounded: raw positions are compressed at the end of each run, 12 MB of positions and
512 KB of events per task, 64 MB for all tasks (oldest first), 40 tasks. **Export all (ZIP)** and the raw archive now
include a `tasks/` folder: every task record, and per task its context and events (JSON, anonymized like the reports)
and its positions (CSV). See [Mowing history](docs/features/mowing-history.md) and
[Logs and data](docs/features/logs-and-data.md).

**Mowing Score**. The end-of-mowing report and the task detail now show a score out of 100 that explains itself:
coverage (real coverage when measured, route progress otherwise), overlaps, pivots beyond those of the prepared
route, reversing beyond what leaving the base needs, and incidents of the task journal, each with its measured value
and the points it takes off. **Compare two mowings** on the Task history page shows two mowings side by side
(settings, duration, recharges, battery, score factor by factor). See
[Mowing Score](docs/features/mowing-history.md#mowing-score).

**Incident Black Box**. While a task runs, the phone keeps a sliding memory of the last minute (robot state, every
command written, app log events, link state); each incident of the task journal (obstacle, bumper contact, blockage,
lift, robot error, STOP, link lost) freezes a black box with the 45 s before it and the 3 s after (incidents less than
10 s apart share one box, 30 boxes per task). The task detail lists them in a **Black Box** section (state at the
incident, robot every 2 s, last commands, log), they are exported with the logs, and the replay jumps from incident to
incident (**Previous incident** / **Next incident**, or a tap on an incident of the journal or **Show in the replay**).
See [Mowing history](docs/features/mowing-history.md#replay-of-the-actual-route).

**Return reserve ("Never Die Outside")**. Far from the base, the robot no longer waits for the low threshold: it
heads back as soon as its battery nears the estimated cost of the return (distance × detour of the real return path,
docking and energy margin included) plus a **return reserve** set in the task settings (5 to 30 %, 10 % by default,
never above the low threshold), then makes the same choice as at the low threshold (finish then go home, or
recharge). The threshold in force is shown next to the battery and sent to the gateway with each tracking job; log
`route_return_reserve`. The simulation applies the same rule: on the reference map, every zone with a short runtime
ends at the base with at least the reserve on each arrival. See
[Return reserve](docs/features/real-mowing.md#return-reserve-never-die-outside).

**Leaving the base with the chassis overlapping the free surface**. When the robot sits on its station with part of
its chassis beyond the free surface (learnt obstacle or no-go zone close behind the base, RTK offset of the charging
position), every exit stopped at the first step with "Sortie de station hors enveloppe sûre". The exit, run by the
gateway or by the phone, now applies the rule already used for a robot overlapping a border: it goes on while the
remaining straight exit only moves the chassis away from what it already covers and ends inside the free surface (log
`route_dock_exit_overlap`); forbidden ground ahead in the corridor still stops it. The refusal now gives its cause and
the pose (position, distance from the base).

**Obstacles that could not be deleted**. Deleting a saved obstacle now also dismisses the bumper contacts recorded at
its place: before, the same contacts made it come back at once as a presumed obstacle, still avoided by routes (and
by the base exit when it sat in front of the station) with no way to delete it. A presumed obstacle can be dismissed
as a whole (**Dismiss** in Difficulties, **Dismiss this presumed obstacle** in its sheet on the map) instead of contact
by contact, and the sheet of a contact covered by a saved obstacle opens that obstacle (**Open the saved obstacle**)
so that it can be resized or deleted. The deletion dialogs say how many contacts will be dismissed.

**Gateway health display**. The Service tab's robot card shows the gateway on the robot as measures instead of a text
line: battery, Wi-Fi with signal bars and quality, rate and temperature side by side, and the first warning in an
orange band. The Wi-Fi gateway page (pilot and gateway phone) shows four tiles (battery and Wi-Fi with a gauge,
temperature, heating) and the phone states as coloured pills. See
[Gateway health](docs/features/gateway.md#gateway-health).

**Charging station: only the useful action**. The **Charging station** dialog follows the charging contact: robot on
its base, only **Leave the station** is shown (with a note on the straight exit and a supervision box about the exit
in front of the station); robot away from the base, only **Recharge**. Without a recent report (Bluetooth older than
15 s, no link), both actions stay offered and the route still checks the contact. Through the Mammotion account, a
robot already on its base no longer offers **Recharge (native Mammotion)**: "Robot on its base: no return needed." See
[Charging station](docs/features/station-and-moves.md#charging-station-robot-connected).

Version 1.15.0 (183): **No-Stop zones of the Luba 2 AWD X and model trial**. Type 25 map elements of a Luba 2 AWD X
are the **No-Stop zones** of the Mammotion app: the robot keeps going there even when its vision module detects an
obstacle (the bumper still stops it). They are now ordinary ground: neither avoided by moves nor refused by the
mowing computation, drawn with a light blue tint and a dashed blue outline. Type 26 (vision obstacle zone, never
observed) is still avoided and still refuses the computation. A map holding these types is now read back from the
local cache (it was written but refused on reading, so read again at every connection). See
[vision module zones](docs/features/supported-models.md#map-of-a-luba-2-awd-x-vision-module-zones).

**Model trial**. The owner of a model in read-only mode can arm, from Service, a 30-minute trial for the connected
robot only, after three confirmations (next to the robot, flat open ground, physical STOP within reach). It opens the
three tests needed to validate a model, and nothing else: the command cutoff test, the joystick bounded to low speed
(≈ 0.3 m/s, ≈ 15 °/s) and the blade test while stationary. Routes, mowing, moves, return to base, gateway tracking,
cutting height and map writing stay refused, at the entry points and by the Bluetooth barrier, which only adds the
bounded motion, manual mowing and knife commands during the trial. The trial ends with its button, at disconnection,
after 30 minutes or for another robot, and is never saved. See [model trial](docs/features/supported-models.md#model-trial).

**LUBA 2 AWD X series unlocked**. `Luba-VP…` robots leave read-only mode and get every control of the LUBA 2 AWD
(motion, blades, routes, mowing, gateway tracking, map writing): same platform and firmware as the validated LUBA 2,
connection, map, camera and STOP checked on a 3000X (DumbyLuba#1). Not driven by DumbyLuba yet: run the command cutoff
test before mowing; vision obstacle zones (type 26) stay avoided. See
[X series](docs/features/supported-models.md#luba-2-awd-x-series-unlocked).

**Obstacles identified without the Contact test, and from the joystick**. The Learn tab of Service → Obstacle tests
no longer waits for a stationary contact on the connection: the slow approach is available at once (it still stops
after 1 m, 30 s or 3 s without moving, and a contact during it validates detection). **Obstacle in front of the
robot** places an obstacle against the bumper from the robot's pose, without any command, with an adjustable distance,
type, radius and margin. While driving with the joystick, a bumper contact (1014, or the collision lock 25 announcing
it) stops the robot and opens the **Obstacle touched while driving** sheet over any screen: keep it with its size, or
dismiss it; the contact otherwise stays on the map (origin "manual control"). See
[obstacles](docs/features/obstacles.md).

**No more app crash while a route is being drawn**. The live map could kill the app in the middle of a route: on a
redraw, the clipping area (zones minus no-go zones) went through a boolean path operation that Skia sometimes refuses,
and Compose turned the refusal into a fatal exception (border loop on the Fold, 2026-10-22, stopped at edge 180/354). The
operation that fails now leaves its shape out of the clip instead, non-finite points (position, trace, vertex) are kept out
of the framing and of the drawn paths, and a view not measured yet keeps a positive scale.

**Robot stuck in self-check 41: weak satellite signal, not a lock**. Self-check values are now named after the table
of the Mammotion app: 41 is "weak satellite signal" (40, 42 and 99 are the other positioning conditions; 11, 23 and
25 match what was already observed). The robot stuck in 41 was shown as locked, with an **Unlock** that could not work
and the advice to press STOP then Start, while the joystick was refused. A note now explains that the positioning is
lost and that there is nothing to unlock; the **joystick stays allowed** (blades OFF, bumper and lift still stop it)
to drive the robot under open sky; mowing and moves stay refused until the signal is back. During mowing, the pause
waits up to 5 minutes instead of 30 s before giving up, then resumes as usual. The condition name shows in the Robot
tab and in the log. See [positioning lost](docs/features/safety.md#positioning-lost-self-check-41).

**Slow approach, gentle driving and contacts while driving**. The obstacle slow approach drove at 20 units, where the
LUBA 2 does not move: it always ended as "Presumed blockage". It now drives at 80 units (≈ 7.6 cm/s), and a halt of
the robot against the object (collision lock 25, or 3 s without moving) is no longer an interruption: the error history
is read for 3 s, a 1014 or the lock give **Contact detected**, a halt after at least 5 cm without any code gives
**Stopped in front of an object** with the obstacle proposed (bumper not validated). Gentle joystick driving no longer
stops with "Wheels commanded without progress": the expected distance only counts the command above the low-speed dead
band (100 units), a lift at a normal speed is still caught. A contact while driving is now detected: the joystick reads
the robot's error history every 500 ms (the LUBA 2 only gives the 1014 there, and nothing read it while driving), and a
stop on wheels without progress keeps the 3 s window for a late 1014. See [obstacles](docs/features/obstacles.md).

**Bumper contact while driving and during the slow approach, for real**. The LUBA 2 only records a bumper contact
(1014) in manual mowing mode (state 20). The joystick and the obstacle slow approach drove it in ready mode (11), so a
pressed bumper produced nothing at all (Fold log of 2026-10-22: error history unchanged, state 11 throughout). Both
now drive in manual mode with blades OFF, renewed every 500 ms like routes do (the approach waits up to 5 s for it to
be confirmed); releasing the joystick leaves that mode. See [obstacles](docs/features/obstacles.md).

**Finishing of the gaps after a mowing**. When a finished mowing leaves at least 1 m² unmowed according to its real
coverage (and no more than 30 % of its zones, where mowing again is the right answer), the end-of-mowing report and
the task sheet offer a **Finishing**: "Left unmowed: 3.2 m² in 4 gaps", **Prepare the finishing**. The button opens
Service → Trial mowing targeting those gaps (outlined in orange) instead of a painted zone. Each gap is widened over
the mowed grass by the lap inset plus 20 cm, so that the lap of each piece runs on its ragged edge and the passes
cover it, even for a gap about 1 m wide where a painted zone of the same gap only left its centre line; along a zone
boundary, the lap is the usual border lap. Every cutting pass is checked against the LUBA 2 footprint on the robot
map (`TrajectoryEnvelope`), and the route is refused above half the cutting length of a new mowing of the zones; the
page shows its length, its share of a new mowing and the envelope result. Same planner, route checks, protections and
resume as any mowing. Measured on the reference map: a 1 m band left across Aire de jeux is closed entirely, a 3 m
band to 2 %, with a route about a quarter of a new mowing. See [real coverage](docs/features/mowing-history.md#finishing-of-the-gaps).

**Transits away from Danger portions and start direction**. Boundary portions typed **Danger** now count: links
between passes and zones, the access to the first pass, returns to the base, recharges and resumes keep the chassis
at least 0.8 m from them, whatever the detour (round the other side of a bed rather than along a drop or a road). A
pass running along the Danger portion is only left and reached straight away, and where no transit outside that band
exists, the usual safe transit is kept: a preference, never an exclusion. The **Start** marker of the map and of the
route preview now carries an arrow showing the direction the robot sets off in. Measured on the reference map: robot
at a far corner of each zone, the chosen start costs 0.7 m of initial transit over the seven zones against 134 m to
the fixed anchor of the plan. See [border types](docs/features/map.md#border-types) and
[nearest start](docs/path-planning/ENGINE.md#nearest-start).

**Border lap adapted to the border types**. The border lap and the pass ends now follow the type of each boundary
portion: **Open lawn** at 2 cm from the outline (cut as close as possible), **Curb** and untyped at the set margin,
**Wall** at least 12 cm (no rubbing), **Danger** at least 55 cm, so that no pass footprint, pivots included, comes
closer than 40 cm (checked with the chassis envelope; an unmowed strip is left there on purpose). The route preview
lists the strategy of each type present ("Borders by type"). The transits, the robot map and the safety checks are
unchanged. See [border types](docs/features/map.md#border-types).

**Mission control in the mowing bar**. During a mowing, the bar shows the robot's deviation from the edge being driven
("Deviation 4 cm left") and the waypoint aimed at with its distance ("waypoint 12/240 in 3.2 m"), directly or through
the gateway, and a live end: "End ≈ 16:40 · 1 h 05 left · 1 recharge left", recomputed from the cutting speed, battery
use and charge rate measured on this mowing (incidents and bypasses included), the launch forecast filling in for the
first minutes ("(forecast)"). See [mowing bar](docs/features/real-mowing.md#mowing-bar).

**Smart resume after a recharge or a blockage**. After a recharge, the robot no longer goes back to the interrupted
point first when that costs transit: the remainder may start with the block (whole cell, or a segment set aside)
that minimises the total transit from the base back to the base, the interrupted cell being finished later from its
interrupted point (2 m saved at least; not with height passes). Applied to the recharge cycle of a mowing and to the
resume of a mowing whose robot charges on the base. Measured on the reference map (four zones): 17 to 35 m of transit
saved depending on the interruption point, every remaining stripe kept. A robot whose wheels turn without moving
(soft ground, root) no longer stops the mowing: the place is recorded as a blockage and bypassed like a bumper
contact. When a bypass is impossible (object too large, no detour, repeated exits at the same place), the segment is
deferred to the end of the mowing with its position and tried again there, given up if the robot is blocked again
(counted as skipped). The save keeps the reordered remainder; "Resume further on" is not offered on it. See
[resume](docs/features/mowing-resume.md#smart-resume-after-a-recharge-or-a-blockage).

**ESP32 gateway brought up to the app**. The ESP32 gateway firmware catches up with the Android gateway on every
point that does not need autonomous tracking: its refusals, link losses and safety stop reports use the same French
protocol texts again (translated into the pilot's language by the app, "STOP écrit…" recognised as a confirmed stop);
the Bluetooth search lists every Mammotion mower (Luba, Yuka, Ezy-, Kumar, Maston) and reports a refused scan to the
pilot instead of an empty list; the blades OFF of its safety stop keeps the cutting height of every model (20 to
100 mm, H versions included, instead of 25 to 70 mm); the serial console command `pair` prints the pairing link of
the Android gateway's QR code. A search requested while the gateway tries to reach its retained robot now cancels
that attempt instead of answering after the app has given up. Fixed: a pilot request arriving while the gateway
connected to the robot or waited for a write confirmation could end that wait early as a success (gateway stuck
"busy", no more reconnection or search, possible restart, write reported confirmed too early). Autonomous tracking
came next (below). See
[ESP32 gateway](firmware/esp32-gateway/README.md).

**Autonomous tracking on the ESP32 gateway** (firmware 0.3.0). The ESP32 gateway now follows the routes prepared by
the pilot on its own, like the Redmi: it announces `autonomy` and `dock-exit` in WELCOME, receives the route and the
free physical surface once, then follows them with the same loop, guards and thresholds as the Android gateway
(C++ port of `LegRunner` and its building blocks: path follower, dead reckoning with the 0.6 s command delay, blade
gates, height, 30 cm deviation and 1 m drift on the return, chassis envelope on the WKB surface, obstacles, collision
lock, station exit, robot telemetry decoded on board, bumper contact and lift, gateway fallen off the robot). A
Wi-Fi outage no longer stops the robot: the tracking carries on, progress and survey samples are handed back when the
pilot returns, the robot stops after 20 min without a pilot, and the gateway asks for the official Mammotion docking
when a return ends with no pilot. A pilot write, a deliberate departure or the new **Stop the autonomous tracking**
button of the gateway page stops it (blades OFF, zero speed). No update over Wi-Fi and no release of the robot while
a tracking runs. ESP32 limits: routes and surfaces of 1.5 MB at most (refused with the reason beyond), no phone tilt
(no Slope/Terrain layer), no overheating stop (no sensor). 43 tests on a simulated robot, not tried on the robot. See
[autonomous gateway](docs/AUTONOMOUS_GATEWAY.md#esp32-gateway-2026-10-23).

**Sync with the Mammotion app: join onto the outline faced in place first**. The straight join from the approach
point to the outline ends half a chassis + 15 cm from the element. Under 25° of misalignment the tracking turns while
moving: that arc took the chassis towards the element and the envelope check refused the join three times
("Join onto the outline interrupted"), on 8 draws of the position noise out of 40 on the simulated robot (also the
occasional failure of the map sync bench test). The robot now faces the join point in place before driving it, after
a recovery too: no join refused in 80 draws. The outline is now also started facing its first edge in place (the join
left the robot up to 25° off, and the arc that corrected it took the chassis towards the element): over 300 draws,
outlines abandoned fall from 17.7 % to 11.7 %, none at the join any more. The remaining ones are safe aborts of the
footprint and corridor checks (nothing recorded, corrections kept: start the sync again), whose margins are kept until
the first real tries. See [map sync](docs/features/map-sync.md#what-is-verified-what-is-not).

**What was tried on the robot**. Most of this version was checked on the simulated robot and the reference map, not
on a LUBA: smart resume, finishing of the gaps, transits away from Danger portions and border lap by type, mission
control, sync with the Mammotion app, and autonomous tracking on the ESP32 gateway (board tried, never on the robot).
The bumper contact in manual mode, the slow approach at 80 units and self-check 41 come from what the robot did
(2026-10-22), but their fixes have not been tried on it yet. The Luba 2 AWD X series has its connection, map, camera
and STOP checked, and was never driven by DumbyLuba: run the command cutoff test before mowing. Keep STOP within reach
for the first mowing with this version.

Version 1.15.1 (184): **map reading that no longer stalls on a drawing**. A tester's export (app 1.15.0, cloud reading, 48
elements announced) stopped at 3 elements every time: the 4th element was a drawing (SVG pattern of the Mammotion app,
`toapp_svg_msg`), never acknowledged, so the robot repeated it five times and went silent until the 90 s timeout. The
reading (Bluetooth and account) now works element by element like the Mammotion app: every reading frame is echoed,
stray ones included; drawings are acknowledged and counted as read without boundary; an element that stops answering
is asked again (5 s / 3 s over Bluetooth, 10 s / 8 s over the account) then left out, and the reading goes on instead
of waiting for the global timeout, which becomes an overall bound (5 min Bluetooth, 4 min account). An element left
out or answered empty keeps the map incomplete, with the count in the message: a no-go zone never vanishes silently.
Element types the application does not interpret (LUBA 3: 21 to 24) no longer keep the map open: they are kept,
drawn and cached, and the mowing computation and the moves refuse the map while it holds them (their types are named).
Each element is now in the log (`map_element`, `map_element_retry`, `map_element_abandoned`, `map_frame_ignored`), and
drawing frames by their identifiers only. Not tried on a robot yet.

**Every map element type known to PyMammotion.** Types 3 (dock transfer zone), 10 (planned lines), 12 (dump spot),
13 (drawing), 18 (mowing progress) and 19/20 (corridor) are drawn only; 21 (virtual wall) is a thick red line that
refuses the mowing computation and the moves; 22 (no-go variant, meaning unconfirmed) is avoided by the moves and
refuses the computation; 23 (rectangular no-go zone of the Mammotion app, LUBA 3) is a hole for the computation and
the moves, like a no-go zone. An unknown type never blocks the reading any more: the element is kept even without
points, drawn, cached (any type is read back), and refuses the computation (and the moves when it is not a closed
outline); the refusal names each element and its type. A frame the reading does not understand is skipped and noted
(`map_frame_error`), a refused element-list frame is asked again; only the size limits end the reading. See
[map element types](docs/features/supported-models.md#map-element-types). Types 21 to 23 are interpreted from
PyMammotion, not from a map read by DumbyLuba.

Version 1.15.2 (185): **model trial on a LUBA 3 AWD whose bumper reads "alert" at rest**. A LUBA 3 owner could start none of
the three tests: the bumper slot of `sensor_status` read 1 ("alert") all the time, bumper free
([DumbyLuba#2](https://github.com/cleborgne-pro/DumbyLuba/issues/2), no log). Arming the trial while it reads 1 now
keeps this value as the robot's resting value: the command cutoff test, the low-speed joystick and the blade test
ignore it, and an error/obstacle bumper value (2–7) or the collision protection still refuses or stops them.
The arming dialog and the armed trial say so; the LUBA 2 is unchanged. Not tried on a LUBA 3 yet. See
[Model trial](docs/features/supported-models.md#model-trial).

Version 1.16.0 (186): **LUBA of the account recognized by its product key**. A LUBA AWD 5000 (LUBA 1, firmware
1.10.5.246) working in the Mammotion app gave "0 LUBA in the account" once signed in
([DumbyLuba#3](https://github.com/cleborgne-pro/DumbyLuba/issues/3), app 1.15.2): the account list kept only the
devices whose name starts with a mower prefix (`Luba`, `Yuka`, `Ezy-`, `Kumar`, `Maston`), and the account name of this
robot carries none. A device is now kept when its name **or** its product key is a mower of the Mammotion table already
used for the model detection (13 LUBA 1 keys, `ModelSupport.isMower(name, productKey)`, `RobotModel.fromProductKey`);
that table holds no RTK station, pool cleaner or charging pile key. Each device left out is logged as
`cloud_device_skipped` with its product key, the start of its name (the model part up to the first `-` or `_` and 2
characters, otherwise 3 characters, never more than half of the name) and its length, never the full name, serial
number or iotId, so the anonymized ZIP export keeps it. An account with devices none of which is recognized now says
"N devices in the account, none recognized as a Mammotion mower: export the diagnostics (Service → Logs → Export all)
and report the model"; an empty account says "No device in the account".
Read-only mode is unchanged: motion stays bound to the validated name prefixes (`Luba-VS`, `Luba-VP`), so a robot listed
by its product key moves no more than before. The Bluetooth scan, which found no robot either (the Mammotion app
probably holds the link), is not changed. See [supported models](docs/features/supported-models.md#models). Not tried
on that robot yet.

**Sync with the Mammotion app: outline no longer driven askew.** On the bench, 35 outline recordings out
of 300 draws of the position noise were abandoned (11.7 %) and the actual chassis of the simulated robot entered the
no-go zone being recorded on 7 draws out of 60: each drive confirmed its heading again over its first 15 cm of straight
line, that is over the short link before the outline, where 1 cm of RTK noise put it up to 10° off, and the robot then
drove the outline that much askew. Two changes of the Fold tracking (`DeadReckoning`): after the first confirmation,
the heading gap is measured again over the whole straight line as long as the robot keeps driving straight (up to 1 m,
≈ 1.4° of noise over 60 cm instead of ≈ 5° over 15 cm); the drives chained by the sync (move, join, outline) keep the
gap of the previous drive when it was measured over at least 40 cm of line and the robot has not moved since
(`NavHeadingMemory`: 30 cm, 5°, 1 min; logged as `nav_heading_kept`). Bench: 1 outline abandoned out of 300 draws
(0.3 %), no contact over 60 draws; `MapSyncBenchTest` now checks the actual chassis never touches the zone. The
measurement over the whole line applies to every drive tracked by the phone (moves, routes, mowing) and by the Redmi
gateway (same code); the ESP32 gateway is unchanged. See [map sync](docs/features/map-sync.md). Not tried on a robot yet.

**Turn Optimizer: lawn friendly U-turns.** Each U-turn between two passes now compares the pivots in place, a rolling
U-turn (Dubins arcs of 0.35 m, 4° per vertex, followed without stopping), a rounded loop and a multi-point turn (never
possible: the tracking does not reverse), each checked on the safe surface and the chassis envelope, and keeps the one
that costs least in duration, lawn wear (degrees pivoted in place) and risk (chassis within 5 cm of the boundary). New
task setting *Advanced settings* · **Lawn friendly** (off by default, routes unchanged): passes taken one in two or
three in each cell so that the rolling U-turn fits, kept only where it costs no more runs and U-turns than the zigzag,
wear weighed in the orientation. Reference map (25 cm): degrees pivoted in place on the passes −53 %, same surface
within 0.1 %; tracking bench: Potager 33 to 36 % less time pivoting in place, whole mission 2 to 5 % longer, Aire de
jeux 5 to 8 % less, same duration within 1 %, deviation ≤ 21 cm. See [U-turns](docs/features/mowing-preparation.md#u-turns-turn-optimizer).
Not tried on a robot yet.

**ESP32 gateway paired with its PWR button (firmware 0.3.1).** Until now the ESP32's code was only shown on the
serial console: with the Fold still holding the Redmi's code, the ESP32 refused it and there was no way to find the
code without a USB cable. A short press on the board's PWR button (it restarts the ESP32) now opens a 3 min pairing
window, shown by an LED double flash: Service → Wi-Fi gateway → **Pair the ESP32 (PWR button)** finds it on the Wi-Fi,
reads its pairing link (`GET /pair`, the same link as the QR code), checks the code with a real session and saves
it. The status page also shows the code and the link during the window. The window opens only after a press or a
power-up (not after a software restart, an update or a crash), closes as soon as a pilot authenticates, and `/pair`
answers 403 outside it. Installing 0.3.1 still needs the USB cable once (an update over Wi-Fi asks for the code). Tried
on the board (2026-10-25, over USB then Wi-Fi): window opened after a power-on reset (USB reset, same EN pin as PWR),
`/pair` 200 with the link and `/status` without the code, code taken from `/pair` accepted by `tools/gateway_client.py`,
window closed right after (`/pair` 403), not opened after a software restart (`reboot`). Opening the serial console
also resets the board and opens the window. App button not tried on the Fold yet.

**ESP32 gateway: route tracking no longer refused for memory, steadier setpoints (firmware 0.4.0).** On 2026-10-25 the ESP32 refused
a 231-edge mowing route twice in a row ("Mémoire insuffisante pour lancer le suivi") after a 1498-edge route: each
tracking created its own task, whose 20 KB stack needs one contiguous block of internal RAM, fragmented by the uploads
and the decoded surfaces. The tracking and the route decoding now run on two workers created at boot, fed through a
queue; envelope surface indexes are kept in PSRAM, and the gateway keeps the last 4 routes and surfaces of each kind
like the Android gateway (it kept 2, while the pilot assumes 4 and does not send them again: "Surface d'enveloppe …
non reçue"). Jerky tracking on the ESP32: the robot notifications were handled by the task that also waits for each
GATT write confirmation, so the telemetry reached the tracking late and stamped late, and the dead reckoning predicted
from a wrong fix time; they now have their own task, as on Android. Queued writes now go out back to back (an idle
wait of up to 20 ms separated them), and the Bluetooth link asks for a 15-30 ms connection interval (default 30-50 ms;
Wi-Fi coexistence makes the ESP32 skip connection events) with reconnection scanning at half duty. Wi-Fi joins the
strongest access point of the network at full transmit power; `/status` adds the largest internal RAM block, the free
stack of each task, the Wi-Fi channel and the last disconnect reason. Native tests added for the workers and the kept
surfaces. Not tried on the board or the robot yet.

**ESP32 gateway: less airtime on Wi-Fi, outages measured (firmware 0.4.0).** The pilot session sent each frame (HEALTH, every robot
response, PING) in its own write; with Nagle off each became a TCP segment and a radio frame, airtime shared with
Bluetooth. Each pass now gathers them into a single write (`gw::proto::gather`, native test), same frames, same order
and same PING rule. The station uses a 20 MHz channel (HT20), sturdier with the weak signal under the shell and
alongside Bluetooth; modem sleep stays at its minimum level. `/status` adds `last_outage_ms` and `max_outage_ms` to its
`wifi` block (from the loss to the new IP address) to tell whether a reconnection exceeds the pilot's 2 s silence
limit. Console output gets a 1 KB transmit buffer so that the robot, notify and pilot tasks no longer wait on the UART.
Not tried on the board yet.

**Border passes joined along their axis, not nose first.** Border mowing of 2026-10-25 (Aire de jeux, swing poles):
after a stop, the link back to a border pass arrived square to it (74° on the replayed case), so the front of the
robot, 35 cm ahead of its centre, went over the border and the tracking stopped again ("Enveloppe robot hors du
couloir sûr"), on each resume further on. A link meeting a pass that lies closer to the outline than the comfort
distance now ends along the pass axis (last segment within 25°, from an approach point inside the zone, at most 3 m
longer), for the drift resume, the link after a contact bypass, the mission start or resume and the other links built
from the robot's pose; the resume searches prefer the nearest entry where this fits to a closer entry met nose first.
`AlignedBorderArrivalTest` replays the field pose on the reference map. See
[real mowing](docs/features/real-mowing.md). Not tried on a robot yet.

**Gateway fall detector: no stop on a stale drop point.** On 2026-10-25 at 15:54:58 the Redmi gateway stopped the
robot with "Passerelle tombée du robot" at a point 1.5 m back left a minute earlier: its signal read −19 dBm until the
end of a tracking and −51 dBm from the start of the next one, and the same phone then drove the robot 12 m with a
steady −24 dBm. The drop point is now only trusted when the first weak reading comes at most 3 s after the last normal
one, or with the robot still within 75 cm of it; otherwise the usual level is learned again. After a real verdict, the
next tracking still concludes from the known drop point. Same rule on the ESP32 gateway (gwcore, firmware 0.4.0). See
[gateway](docs/features/gateway.md). Not tried on a robot yet.

**Short positioning losses ridden through during a route.** Under the raised play house of the Aire de jeux
(2026-10-25), the robot raised self-check 41 "weak satellite signal" (RTK float) for one second at 15:38:21 and
15:51:26, then for two minutes at 15:38:40; the route stopped at once each time, while the robot kept publishing
moving positions and accepted the commands (driven out with the joystick, protection still raised). A positioning
condition (40, 41, 42, 99) with the robot still in manual control is now ridden through for up to 20 s and 5 m from
where it appeared, every other check unchanged; beyond, the usual stop and 5 min pause. Same rule on the Fold, the
Android gateway and the ESP32 gateway (`PositioningGrace`, gwcore, firmware 0.4.0). See [safety](docs/features/safety.md#positioning-lost-self-check-41).
Not tried on a robot yet.

**Deleted obstacles no longer come back.** Contacts the robot dates more than 15 s before they are read are no longer
placed at the robot's current position: on 2026-10-25 the contacts of the obstacle learning trials on the swing poles,
read 20 to 63 s later while driving by hand, were logged about 1 m away and every mowing computation then avoided them
as presumed obstacles. The resume of an interrupted task also leaves out the presumed obstacles of its start that were
deleted since (contacts dismissed). See [obstacles](docs/features/obstacles.md) and [resume](docs/features/mowing-resume.md).

**Self-check 25 against a no-go zone: no phantom obstacle, joystick allowed.** Border mowing of 2026-10-25 at
15:33:37 (Aire de jeux): pivoting at a corner of the border pass, the robot stopped with its centre 18 cm from a no-go
zone and the rear of its chassis inside it, and raised self-check 25 ("outside the task area") without any contact
code. Taken for a collision lock, it left an estimated obstacle in front of the robot, a back-off was refused (the
no-go is right behind), the joystick was refused and ten **Unlock** attempts failed until the robot was pushed by hand.
With the robot centre inside a no-go zone or within 35 cm of it, bumper and lift clear, a route now stops on 25
without a contact code, without recording an obstacle or backing off, and keeps its progress for the resume; the
joystick ignores 25 there as beyond the map, and the map shows "Against a no-go zone (self-check 25): drive the robot
out with the joystick" instead of the **Robot stuck** panel. The move to a point keeps its stop there. Elsewhere 25 is
handled as before. `OffMapLatchTest` replays the pose on the reference map. See
[safety](docs/features/safety.md#self-check-25-beyond-the-mapped-zones-version-1110). Not tried on a robot yet.

**Route start through a gateway: report subscription no longer stops the task.** On 2026-10-25 at 15:31:31 a border
task through the Redmi stopped 2 s after its start ("timeout GATT (ROUTE_REPORTS sans confirmation en 1,5 s)") and the
link closed; the same task restarted 8 s later without trouble. The report subscription of a route start is now
handled like the other link keepalives through the gateway (5 s, awaited across a Wi-Fi cut, then dropped); setpoints,
STOP and blades keep the strict 1.5 s.

**A gateway left on no longer takes the robot back from the one in use.** On 2026-10-25 at 15:23 the robot was
restarted under the ESP32 gateway in use: the ESP32 then saw no advertisement for five minutes and the Fold found no
LUBA over direct Bluetooth either, because the Redmi gateway, idle but still retaining the same robot and retrying
every 10 s, had reconnected first (a LUBA accepts a single Bluetooth connection and stops advertising while held). Both
gateways (Android and ESP32, `gw::ReconnectPolicy`) now retry on their own only while in use (pilot connected,
autonomous tracking) and for 10 min after; beyond, a link that is up is kept, but once lost the robot is left to the
device using it and reconnected as soon as a pilot asks for it. The gateway page shows "not connected: gateway unused
for 10 min", the ESP32 `/status` gives `retry_paused`. See [gateway](docs/features/gateway.md). Not tried on a robot
yet; the ESP32 needs firmware 0.4.0 and the Redmi the new app.

**ESP32 gateway: Wi-Fi without power save next to Bluetooth (firmware 0.4.0).** The gateway firmware moves to version
0.4.0 (`gateway-0.4.0` in `/status` and on the console, after 0.3.1), which gathers the ESP32 changes of this entry,
and from arduino-esp32 2.0.17
(ESP-IDF 4.4.7) and NimBLE-Arduino 1.4.3 to arduino-esp32 3.3.12 (ESP-IDF 5.5.5, pioarduino platform 55.03.312-1,
PlatformIO Core 6.2.0 or later) and NimBLE-Arduino 2.5.2. IDF 4.4 refused Wi-Fi without modem sleep while Bluetooth
runs, so the station only woke at the router's DTIM beacons, the main cause of receive latency from the pilot; IDF 5
accepts it. The station now runs with `WIFI_PS_NONE` by default; the console command `wifi-ps none|min` (stored)
switches back to modem sleep to compare both on the board, a refused `none` is logged and falls back to `min`, and
`/status` gives the mode in force (`wifi.ps`). The radio is still shared with Bluetooth, the gain is to be measured.
Protocol, safety stop, PWR pairing, Bluetooth parameters, OTA with rollback and saved settings are unchanged. A board
in 0.3.1 takes the image over Wi-Fi with its old IDF 4.4.7 bootloader: tried on the test board on 2026-10-27, with
0.3.1 rebuilt from 596660fd and written over USB with its own bootloader, partition table and `boot_app0` (flash not
erased, NVS kept). A reset before the 60 s confirmation brought 0.3.1 back ("the new version did not start (app1)");
the next update (1,642,352 bytes sent and written in 15.2 s) restarted on `app1` in `pending_verify` and was
confirmed after 60 s; `/status` then gave `gateway-0.4.0`, `wifi.ps: none`, `heap_internal_free` 74,392 and
`heap_internal_min` 72,096 bytes, with the Wi-Fi network, the code and the retained robot kept. The bootloader read
back afterwards is still the IDF 4.4.7 one, as on the boards in service (OTA never writes it). Image 95.4 % of the
OTA slot (78.1 % before), 83.5 % with the ESP-IDF configuration below. See
[ESP32 hardware](docs/features/esp32-hardware.md) and the
[firmware README](firmware/esp32-gateway/README.md#toolchain-arduino-esp32-3x-esp-idf-55). Latency gain not measured
with the robot yet.

**ESP32 gateway: internal RAM freed with an ESP-IDF configuration of its own (firmware 0.4.0).** With the precompiled libraries of
arduino-esp32 3.3.12, a trial of three 990 KB routes and three 2,000-vertex surfaces uploaded back to back left as
little as 548 bytes of internal RAM (the RAM of the task stacks, Wi-Fi and Bluetooth). `platformio.ini` now has
pioarduino rebuild the Arduino IDF libraries (`custom_sdkconfig`, about 3 min on the first build): Wi-Fi and lwIP
buffers in PSRAM (`CONFIG_SPIRAM_TRY_ALLOCATE_WIFI_LWIP`, 6 static TX buffers), `malloc` blocks over 256 bytes in
PSRAM (`CONFIG_SPIRAM_MALLOC_ALWAYSINTERNAL`, 4,096 in the core), `esp_timer` and timer service stacks back to 4 KB
and 2 KB, Bluetooth controller in BLE-only mode for one link without the Bluedroid host, NimBLE host memory in PSRAM;
Zigbee, RainMaker, Insights, provisioning and other unused components are left out, and `tools/drop_unused_libs.py`
keeps the Matter and modem libraries off the link line (13.4 KB of static RAM). Flash and PSRAM keep the 80 MHz of
the precompiled libraries (`custom_sdkconfig` sets it back: the rebuild would derive 40 MHz from the board). Same
trial on 2026-10-26: lowest internal RAM 61,256 bytes (74 KB free at rest instead of about 22 KB, largest block never
under 61 KB), static RAM 63,339 bytes (78,000), IRAM left 13,121 bytes (2,653), image 83.5 % of the OTA slot
(95.4 %), all blobs accepted, no Wi-Fi outage, no restart. `/status` adds `heap_internal_free` and `heap_internal_min`, the console state line the
same two values. Task stacks in PSRAM were rejected: the board's ESP32 is a revision 1.0, whose PSRAM cache bug
rules out ROM, Wi-Fi and Bluetooth code and flash writes on such a stack. Bootloader (byte for byte), image header
(DIO, 40 MHz, 4 MB), flash and PSRAM speeds, partition table, rollback, Wi-Fi power save, protocol, safety stop and
PWR pairing are unchanged; 199 native tests pass. **The robot
was not connected during the trial** (the LUBA was not advertising: gateway attempts timed out, scans from the gateway
and a Mac found nothing, the Redmi held no link), so its share of the memory is still to be measured; the update
from 0.3.1 through an IDF 4.4.7 bootloader was tried on 2026-10-27 (above). See the
[firmware README](firmware/esp32-gateway/README.md#esp-idf-configuration-of-the-gateway-internal-ram) and
[ESP32 hardware](docs/features/esp32-hardware.md).

**Robot trial plan for the three NOW roadmap items.** [docs/ROBOT_TRIAL_PLAN.md](docs/ROBOT_TRIAL_PLAN.md) gathers
in one field session the autonomous tracking by the Redmi gateway, the motor watchdog with the recharge/resume cycle
and the map sync with the Mammotion app: order of the day (blocks B0 to B9, about 8 h), preparation, safety rules,
steps with the app labels, measurements, proposed thresholds to agree on, gaps that the app cannot measure yet, and a
report template (`docs/ROBOT_TRIAL_<date>.md`). It notes that with the gateway the return-reserve threshold is fixed
when each tracking job is handed over, so the reserve is judged on a tracking started far from the base. The
documentation no longer says the ESP32 gateway lacks autonomous tracking (announced since firmware 0.3.0; gateway page
section renamed "Autonomous tracking (Android and ESP32 gateways)"), and the docs index and milestone M8 of
FEATURES.md no longer describe the autonomous gateway as never tried on the robot (used from Oct 14 to 16, full
checklist still to run). No code change.

**Mammotion patterns drawn on the map.** The drawings placed in a zone with the Mammotion app (SVG patterns, map
element type 13) were acknowledged and their content dropped: the map reading now keeps each `svg_message_t` by
`dataHash` and `currentFrame` (repeats kept once, a series with another frame count replacing the previous one, a
single frame when `totalFrame` is 0), joins `svg_file_data` in frame order and places the tile from the last frame:
centered on `x_move`/`y_move`, base size × scale (0 meaning 1), turned counterclockwise by `rotate` radians, SVG
stretched over the tile with its Y axis flipped. A tile pushed by the robot into a zone of the list (its parent
`paternalHashA`) is kept too. A minimal SVG reader written for it (`SvgOutline`, no new library, never throws) reads
paths (M L H V C S Q T A Z, absolute and relative), rectangles, circles, ellipses, polygons, polylines, lines, groups,
transforms, `fill="none"` and `fill-rule`, flattening curves to 2 cm on the map; a text that is not SVG (built-in
pattern name) or over 256 KB or 20,000 points keeps the tile footprint only. Active patterns are drawn as a light
purple fill with a thin outline and a dotted tile, switched-off ones (`hide_svg`) as a faded dotted tile only, over
the zones and under the no-go zones and routes; new **Patterns** switch in Map sheet · *On the map* (on by default,
older saved settings keep it on), "· N patterns" at the end of the map source, at most 64 patterns and 2 MB of SVG
per map, `map_drawing` log entry with length, file name, placement, hidden flag and parent zone (never the SVG). The
patterns are cached with the map (an older cache without them is read as before, an unusable pattern is left out
alone). Reading progress, acknowledgements and retries are unchanged; the mowing computation and the moves ignore the
patterns as before. Placement and assembly come from two community implementations and the only published example.
First real check on 2026-10-27: a text added to the map in the Mammotion app (two frames numbered 1 and 2, rotated
about −0.39 rad, scale 1) was imported and drawn correctly in its zone, which confirms the centering, the base size,
the counterclockwise rotation, the Y flip and the frame numbering; a scale other than 1, a single frame at 0, a
switched-off pattern, a viewBox with other proportions and pushed tiles are still to be confirmed on a capture. See [map](docs/features/map.md#loading-a-map)
and [protocol](docs/MAMMOTION_PROTOCOL.md#map-and-account--research-for-milestone-5).
The map page now shows a capture of that real map with the pattern drawn in its zone (`docs/images/map-patterns.png`).

**Direction of the passes: manual angle.** Task settings get a *Direction of the passes* group under *Route mode*:
**Automatic** (default, the cheapest direction of each zone, plan unchanged: same `planHash` on the seven zones of the
reference map in Zigzag, Checkerboard and Optimized) or **Manual**, one angle for the whole task from 0 to 175° in 5°
steps, counter-clockwise from the map's x axis (both families angle and angle + 90° in Checkerboard). The manual angle
is the only candidate of every zone and is never replaced: a zone that cannot be mowed at this angle leaves the route
not validated, with "Use Automatic." in the check. The preview gives the direction of each zone ("Piscine 59° ·
Figuier 99°"). Optimized ignores the setting (disabled group, with a note); the choice is kept with the other task
settings. Reference map at 25 cm: mission duration −6.8 to +9.3 % against Automatic in Zigzag, −1.2 to +5.5 % in
Checkerboard, every plan valid, computation about half of Automatic (×0.46 to ×0.53). `Preview` carries the row phase and the
pattern applied per zone (`zonePhases`, `zoneModes`), saved in the mission checkpoint (older saves still read). See
[direction of the passes](docs/features/mowing-preparation.md#direction-of-the-passes) and the
[design note](docs/path-planning/PATTERNS.md).

**Direction of the passes: change every session.** A third choice, **Each session**, moves each zone at least 45° away
from the direction of its last real mowing (both families in Checkerboard) when that costs at most 5 % more in the
ranking of the directions, otherwise keeps the automatic direction and shifts the rows by 0.3 spacing (centred, then to
one side, then to the other), so that the same direction and rows never come twice in a row. The direction, row phase
and outline of each zone mowed at 50 % or more (interrupted and resumed mowings included) are kept on the phone
(`zone-orientations.json`, each write merged with the file, so a mowing that ends before the app has read it keeps
the other zones); survey routes, computed on merged outlines, give no zone to their paths; each cutting path counts for the zone it was planned for (`Preview.pathZoneIds`, saved in
the mission checkpoint, older saves read with the zones found from the geometry), so a border loop along an overlapping
neighbour counts for its own zone; a retraced zone and a first mowing find nothing to use, Optimized neither uses nor
changes it, and simulations read it for their preview but do not update it. The
preview shows "(shifted by 8 cm)" after the angle of a zone whose rows are shifted. Reference map, four sessions after
an automatic one on each zone in Zigzag and Checkerboard: 40 of 56 sessions change direction by 45 to 78°, 16 shift
the rows, mission duration −7.0 to +6.2 % against Automatic, coverage within 0.17 point, computation time ×0.96 to
×1.10 of Automatic. See
[direction of the passes](docs/features/mowing-preparation.md#direction-of-the-passes).

**Zamboni mode (experimental).** A fourth route mode, **Zamboni**, keeps the passes of Zigzag (same direction, rows
and surface) and changes their order inside each regular cell: two passes in a row are at least three rows apart at
25 cm (room for a rolling U-turn of 0.35 m) and a pass is taken only once every pass more than 8 rows behind it is
mowed, so the mowed part advances as one block and a stop leaves no isolated stripe in the cell. The order is found
exactly per cell by a sliding-window dynamic programme (`map/ZamboniOrder.kt`, at most 4,096 states per layer,
cancellable) on the duration-plus-wear objective of *Lawn friendly*, with every U-turn checked like the zigzag ones
(safe surface, chassis envelope); a U-turn that does not fit becomes a link, cells under 8 passes (at 25 cm), spacings
under 7 cm and cells where the order would cost more keep the zigzag, and the runs of a cell are mowed in their order.
The direction of the passes applies; *Lawn friendly* is shown on and disabled ("Always on in Zamboni: the order
weighs duration and lawn wear."); the tile note and the preview say "experimental" until the 0.35 m radius is
validated on the robot. Reference map at 25 cm: pivots in place ×0.81 of Zigzag, wear ×0.94, pass duration ×1.037,
mission −10.4 to +2.9 %, coverage within 0.11 point, computation ×1.24, front at most 8 rows; only 38 % of the U-turns
of the regular cells roll, because most pass ends of this map lie along slanted borders where a rolling U-turn would
leave unmowed ends (square to the border, a rectangle: pivots 7020° → 0°, wear ×0.41); these values replace the first
targets of the design note. Tracking bench: largest deviation 0.20 m, no pivot in a pass. Zigzag (fast and Lawn
friendly), Checkerboard and Optimized plans are unchanged (same `planHash`). See
[Zamboni](docs/features/mowing-preparation.md#zamboni-experimental) and
[Zamboni order](docs/path-planning/ENGINE.md#zamboni-order). Not tried on a robot yet.

**Spiral mode (experimental).** A fifth route mode, **Spiral**, mows each zone with passes parallel to its boundary,
joined into inward spirals without U-turns (`map/SpiralSweep.kt`): rings offset by the spacing from the area where the
zigzag passes stop, convex corners rounded to the 0.35 m follow radius, a gentle slant from one ring to the next placed
on a long straight stretch, slits to go round no-go zones and obstacles, one spiral per part where the rings split, and
the centre, thin parts and gaps merged into a few pockets mowed in zigzag. Every ring is checked on the safe surface and
the chassis envelope; a spiral can be entered at either end. The spiral is computed together with the zigzag of the
zone and kept unless it mows more than 0.2 point less; otherwise the zone is mowed in that zigzag and the preview says
"Spiral not possible on Figuier: zigzag used". The direction of the passes and *Lawn friendly* are disabled in Spiral;
the tile note and the preview say "experimental". The five mode tiles now sit on two rows of three equal tiles so that
their labels stay whole on a folded Fold. Reference map at 25 cm: spiral kept on 6 of 7 zones (Figuier in zigzag),
coverage within 0.10 point, cutting length ×1.006 to ×1.142, mission +5.5 to +21.6 % and pass duration ×1.26 to ×2.5
(the rings follow every bend of the recorded boundaries; the pockets are short zigzags), computation ×1.24 (target
×1.0: the zigzag is computed anyway for the comparison and the fallback); rectangle 16 × 11 m: same surface, length
×1.003, 2 U-turns instead of 39. Tracking bench: largest deviation 0.20 m, no pivot in a stripe. Zamboni: a zone none of
whose cells could be reordered now gets "Zamboni on <zone>: no regular cell, zigzag order" in the preview
(`Preview.zoneReorderedCells`, saved in checkpoints). Zigzag (fast and Lawn friendly), Checkerboard, Optimized and
Zamboni plans are unchanged (same `planHash`). See [Spiral](docs/features/mowing-preparation.md#spiral-experimental)
and [Spiral](docs/path-planning/ENGINE.md#spiral). Not tried on a robot yet.

**Zamboni: a dead end in the order no longer refuses the route.** The runs of a Zamboni cell are chained (entered at
one end, then driven in their order); on Aire de jeux at a manual 0°, 115° or 155°, this order left no safe link to the
rest of the zone and the route was refused ("No safe link to the remaining blocks") although Zigzag mows these angles.
Such a plan is now computed once more with that zone ordered as in Zigzag (same runs, no chain) and kept if it is
validated; the preview says "Zamboni on <zone>: no safe link in the Zamboni order, zigzag order"
(`Preview.zoneReorderedCells` −1). Plans validated today, in every mode, are unchanged (same `planHash`). See
[Zamboni order](docs/path-planning/ENGINE.md#zamboni-order).

**Route preview after a settings change.** Changing a task setting (mode, spacing, direction, height, borders…) and
then tapping *Route preview* failed with "Map changed: recomputation required": the button kept the computation of an
older screen state, because two references to one local function compare equal whatever values they capture, and
Compose reused the first one. The map screen callbacks (route preview, simulation, start, station actions, resume) and
those of the Service test pages now always run on the latest state, through one stable callback
(`ui/components/LatestAction.kt`). A map or obstacle change during the computation still refuses the route. Route
plans are unchanged (no planner change). See [map screen callbacks](docs/ROBOT_ROUTE_BLE.md#map-screen-callbacks-latest-composition-oct-27).

**Manual direction chosen on the map.** In *Direction of the passes* → **Manual** (Zigzag, Checkerboard, Zamboni), a map
of the chosen zones now sits under the *Angle of the passes* slider: zone outlines and no-go zones crossed by light
guide lines at the chosen angle (both families in Checkerboard), with the angle in its corner, redrawn on every 5° step.
Drawing a finger across the map along the wanted direction sets the angle; two fingers move, zoom and turn the view.
Nothing is computed while the angle is chosen: the guide lines are straight lines clipped to the zones minus their
no-go zones (`map/OrientationGuide.kt`), with a readable spacing rather than the real one, drawn in the map frame of the
route preview; *Route preview* then computes the route at that angle, as before. Automatic and Each session are
unchanged, and so are the plans of every mode (no planner change). See
[direction of the passes](docs/features/mowing-preparation.md#direction-of-the-passes).

**Spiral from the edge or from the centre.** In *Route mode* → **Spiral**, a *Spiral direction* setting now sits under
the tiles: **From the edge** (default) or **From the centre**, kept with the other task settings (`spiral_direction`;
an unknown value reads back as From the edge) and while another mode is chosen. The route preview shows "Spiral from the
edge (experimental)" or "Spiral from the centre (experimental)", and the Spiral note follows the choice. From the edge
is the spiral as before (same `planHash` on the seven zones of the reference map in Spiral, Zigzag, Zamboni and
Checkerboard). From the centre keeps the same rings and pockets and drives every chain backwards, from its innermost ring
out to its outer ring, the chain built nearest to the base last (it ends at the boundary near the base). Each reversed
chain is checked again (safe surface, chassis envelope with the pivots at its vertices: the check is not symmetric for a
chassis whose front and rear overhangs differ); one refused backwards keeps its inward direction. The zigzag of the
centre a chain starts from is mowed first, then the chain is entered at its centre end only, and where the rings split
the chains of the inner parts come before the one around them (`SpiralSweep.Result.parents`, `Preview.outwardRuns`,
applied by `LocalMowingOrder`); other modes and the edge direction order as before. When this order finds no safe link
to the remaining blocks on a zone, the zone is planned from the edge and the preview says "Spiral from the centre not
possible on <zone>: spiral from the edge used" (`Preview.zoneReorderedCells` −1). A resume drives the saved route, so it
keeps its direction; the order of the cores and inner chains, and of every path mowed before a chain near its centre
end, is saved with it (`Preview.outwardPaths`, mission checkpoint), and the smart resume after a recharge refuses an order that would drive a chain before a part of its core
or of the chains inside it still to mow (`SmartResume.outwardRules`; on Enfer it moved the core passes to the end to save
about 7 m of transit). Reference map, 25 cm: from the centre on 5 of the 6 spiral zones (Aire de jeux from the edge),
coverage unchanged, mission −0.0 to +4.8 %, transit up to +52 m (Piscine); 12 × 8 m rectangle: same chain and coverage,
core first, mission +0.2 %. See [spiral direction](docs/features/mowing-preparation.md#spiral-direction) and
[Spiral](docs/path-planning/ENGINE.md#spiral). Not tried on a robot yet.

**ESP32 gateway on the Olimex ESP32-S3-DevKit-Lipo (firmware 0.5.0).** The gateway firmware moves to version 0.5.0
(`gateway-0.5.0`) and builds for a second board, the Olimex ESP32-S3-DevKit-Lipo (EA variant: ESP32-S3-WROOM-1(U)-N8R8,
8 MB flash, 8 MB octal PSRAM, u.FL antenna), now the default environment: `pio run -e s3lipo -t upload` through its
USB-UART port, `pio run -e ota-s3lipo -t upload` over Wi-Fi. The T-Call V1.3 boards in service keep `tcall` and `ota`.
What depends on the board sits in `src/board.h`: on the T-Call, 2G modem off, LED on GPIO 13 and IP5306 power manager
as before (same ESP-IDF configuration, partition table and bootloader byte for byte, same static RAM; the code only
moved); on the Olimex board, LED on GPIO 38 (active low), cell voltage on BAT_SENS (GPIO 6, 16 ADC samples averaged)
and 5 V presence (USB or Qi receiver) on PWR_SENS (GPIO 5). Its level comes from a conservative Li-ion curve read under
the board's load (`gw_battery`, gwcore, 7 new native tests: 0 % at 3.40 V, 4 % or less below 3.50 V), so the gateway's
cutting rule (board battery at 4 % or less with no power: blades forbidden) comes well before the cut-off of a
protected cell; while 5 V is present the level is unknown (the pin reads the charger, 4.2 V even with no cell fitted)
and charge full is never known (CHRG not wired to the ESP32). `/status` adds `board` (`tcall` or `s3lipo`) and
`power.battery_mv` (−1 on the T-Call); the IP5306 fields stay on the T-Call only. The refusal text sent to the pilot is
unchanged (the Android gateway's, which the app translates). Olimex build: partition table `ota_8mb.csv` with two OTA
slots of 4,128,768 bytes (2.1 times the T-Call's, rollback and core dump kept; image 1,606,976 bytes, 38.9 %; T-Call
image 1,641,776 bytes, 83.5 %), and the T-Call's ESP-IDF configuration carried over to the ESP32-S3 keys
(controller only without the IDF NimBLE host, no BLE mesh, PSRAM malloc threshold and timer stacks; no
`-mfix-esp32-psram-cache-issue`, which only concerns the T-Call's ESP32). Building one board after the other rebuilds
the Arduino IDF libraries (142 s and 108 s measured instead of 35-37 s). The board needs a **protected 18650** (no cell
protection on the board), its polarity checked with a multimeter, and charges at about 100 mA (about 34 h for an empty
3,400 mAh cell). The diagnostics firmware stays T-Call only. **Nothing was tried on the Olimex board**: not received
yet. 206 native tests (199 before). See [ESP32 hardware](docs/features/esp32-hardware.md) and the
[firmware README](firmware/esp32-gateway/README.md#boards).

**Qi enclosure for the Olimex ESP32-S3-DevKit-Lipo-EA.** The Qi enclosure (`hardware/luba-esp32-qi`) is adapted to the
Olimex ESP32-S3-DevKit-Lipo-EA instead of the LILYGO T-Energy S3, the board the gateway firmware targets with `s3lipo`.
The board clips into a printed cradle without soldering; a protected 18650 sits in a separate holder with a JST plug
(polarity to check with a multimeter); a flexible u.FL antenna is bonded inside the end wall, away from the Qi coil and
the cell; the Qi receiver takes the native USB socket and the USB-UART one is left free for flashing. The inside is
6 mm wider (enclosure 82.2 × 136.2 × 32.2 mm) and the transmitter mount is unchanged. The generator checks the new
parts, cables and antenna distances. README, STL files, 3D viewer and images are updated. Not mounted on the robot yet.
See [ESP32 hardware](docs/features/esp32-hardware.md#contact-charged-enclosure) and the
[enclosure README](hardware/luba-esp32-dock/README.md).

Version 1.17.0 (187): **bumper "alert" at rest of a LUBA 2 AWD 3000X no longer blocks the control**. A 3000X owner
(`Luba-VP`, firmware 1.30.31.19, app 1.16.0) got bumper alerts with no contact and could not drive the robot at all
([DumbyLuba#1](https://github.com/cleborgne-pro/DumbyLuba/issues/1)): in the logs of 2026-10-20 and 2026-10-28 the
bumper slot of `sensor_status` (bits 0–2) reads 1 ("alert") in all 1,663 reports, on the base and while the robot
drives itself back to it, with self-check 10 and no contact code (1014) in its error history, and the joystick, the
route ("Mowing refused: Bumper health alert"), the command cutoff test and the obstacle tests were refused every time.
On a validated model the app now learns a resting value on each connection (`protocol/BumperRest.kt`): when the slot
reads 1 from the connection on and a report arrives with the robot ready, no collision lock (25), no contact code and
no motion driven by the app, every guard sees it as clear (`RobotBle.guardSensors`). An error/obstacle value (2–7), a
contact (1014) and the collision lock (25) still refuse and stop; any other value read during the connection forgets
the resting value until the next connection, so an alert that appears, while driving in particular, stops and
refuses as before, and its refusal now says to check the bumper and to reconnect the robot stopped if the alert stays.
While a resting value is learnt, routes are tracked by the pilot rather than handed to the gateway, whose guards do
not know it. Logged (`bumper_rest_learnt`, `bumper_rest_forgotten`), shown in Service → Obstacle tests ("alert 1 (at
rest)") and Service → Sensors. The LUBA 2 AWD whose bumper reads 0 is unchanged, and so is the model trial of the
other models (DumbyLuba#2). 14 new tests (`BumperRestTest`, `RobotBleBumperRestTest`). Not tried on a 3000X yet. See
[Bumper "alert" at rest of the X series](docs/features/supported-models.md#bumper-alert-at-rest-of-the-x-series).

**Cutting deck kept at its height while driving with the joystick.** On a LUBA 3 AWD, the deck moved while
driving with the joystick ([DumbyLuba#2](https://github.com/cleborgne-pro/DumbyLuba/issues/2)). To receive the bumper
contact, the joystick holds the manual mowing mode with blades stopped (`mow_ctrl_by_hand`, renewed every 500 ms), and
that command always carries `cut_knife_height`, which the robot applies: it was the last height requested by the app,
60 mm after a connection, so a deck set elsewhere went to 60 mm at the first gesture. The joystick and its exit on
release, the STOP, the slow approach and the stationary bumper test now send the height the robot reports
(`HoldHeight`, `RobotBle.holdHeightMm`). The moves with blades stopped had the same fault through the 60 mm default of
`NavConfig` (move to a point and its resume, obstacle bypass, frontal border test, map sync): they keep the
reported height too; the cutting test while moving keeps its chosen height. Reported height
unknown or outside the connected model's range: the last height requested in the app (height setting, blade test,
route), or 60 mm, brought into that range, never an exception. A height setting, a blade test, a route or a cutting
test in progress keeps sending its own target, STOP included. 9 new tests: 5 in `HoldHeightTest`, and on the bench
(deck at 35-50 mm) joystick with release and STOP, height setting then joystick, move to a point and slow approach;
the joystick, move and approach ones failed before the fix, with 60 mm sent. See [manual control](docs/features/manual-control.md#cutting-deck-height-while-driving).
Checked on the test bench only, not tried on a robot yet.

**ESP32 enclosure charged by contacts at the base.** The wireless charging of the ESP32 enclosure is
dropped (decision of 2026-10-27, design record [docs/CONTACT_CHARGING_DESIGN.md](docs/CONTACT_CHARGING_DESIGN.md)).
Two stainless A4 plates (54 × 36 × 1 mm, 20 mm apart) sit flush in a 5 mm lid without a window, each held by a
countersunk M3 screw with an O-ring under the lid and a ring terminal; two stainless spring blades (1.4310, 10 × 0.30 mm,
36 mm free, knee R4 and a 6 mm nose) hang from a new blade holder under the garage roof, on the same M6 rods and roof
bridge (`05_roof_bridge.stl` byte for byte identical). A 25° entry ramp (new `07_entry_ramp.stl`) bonded to the lid end
lifts the blades, which press the plates with 1.26 N (4.2 mm of flexion, holder 3.0 mm above the lid, set with a
gauge). Height window +2.5 / −2.5 mm, tolerances ±24 mm along and ±13 mm across. The 5 V of a USB charger goes through a
PTC at the garage end, the blades and plates, then a USB-C male adapter in the board's native socket with a TVS across
VBUS and GND. The board sits 8 mm lower (snap arms 12 mm), the flange screws become M3 × 14, the receiver patch, foam and
transmitter are gone, and the enclosure sits about 41 mm behind the camera. The generator recomputes and blocks on the
blade forces (0.4–2.5 N with ±20 % stiffness), the stress (0.7 of the yield at the geometric hard stop), the window, the
buckling load, the overlap of each blade on its own plate over the stop tolerances and its distance to the other plate,
the plate layout (screw heads, seal, vent, lid left under the plates, O-ring squeeze), a scan of the knee rolled over
the lid, plates, screw heads and ramp (steps, slopes), the ramp depth and bond, the robot passing under the rigid holder
at the top of the window, the holder (PG7 wall, slot, clamp screws recessed, camera gap), the roof clearance, the rod
travel, the lid height and every part, wire and envelope against the enclosure and each other. The folder is renamed
`hardware/luba-esp32-dock` (viewer `luba-esp32-dock.html`, mode "+ Blade mount", details "Contact charging" and "Blade
holder", blades shown in their docked pose), the six README images are retaken by the new `cad/render_images.py`, and the
README gives the shopping list (about €95–125), cutting, assembly, bench tests, setting, multimeter checks, power budget
and the points to check. Firmware unchanged: `power.vin_present` already shows the contact (comments updated only).
**Nothing was built or tried on the robot.** See [ESP32 hardware](docs/features/esp32-hardware.md#contact-charged-enclosure)
and the [enclosure README](hardware/luba-esp32-dock/README.md).

**LUBA 1: navigation messages addressed to the main controller** ([DumbyLuba#3](https://github.com/cleborgne-pro/DumbyLuba/issues/3)).
Every navigation message (map reading and its acknowledgements, routes, task control, return to base, leaving the
base, map writing) was addressed to `DEV_NAVIGATION`; PyMammotion (`get_msg_device`) does so only for the LUBA 2 and
later models and keeps `DEV_MAINCTL` for the LUBA 1. In the logs of the issue, a LUBA AWD 5000 (firmware 1.10.5.246,
direct Bluetooth) confirmed the 15 map requests but never sent a navigation frame back. The receiver now follows the
detected model (`Commands.navReceiverFor`): `DEV_MAINCTL` for a LUBA 1, `DEV_NAVIGATION` for every other model and for
an unknown robot (unchanged). It is chosen at the Bluetooth connection, for each account robot (name and product key)
and for the docking of the Android gateway; the ESP32 gateway is unchanged (validated LUBA 2 only). The read-only
barrier and the cloud barrier accept a navigation message only when it is addressed to the receiver of the model, and
the `map_start` event logs the receiver used. New tests: receiver per model, both barriers per model, and a LUBA 1 on the
test bench whose simulated firmware only answers `DEV_MAINCTL` reads its map. Not yet checked on a real LUBA 1. See
[supported models](docs/features/supported-models.md) and the [protocol notes](docs/MAMMOTION_PROTOCOL.md).

**Mammotion account number removed from the logs** ([DumbyLuba#3](https://github.com/cleborgne-pro/DumbyLuba/issues/3)).
The robot echoes the Mammotion account number in the `subtype` field of every protobuf reply, and the decoded form of
each received message kept it in clear: a public export carried it in 380 `protobuf_decoded` lines. The anonymized
exports now replace `subtype`, `user_account` / `userAccount` and `preemptAccount` in the decoded messages (sensor
probe `lastPerception` included), in any JSON field (number or string) and in free text (`userAccount=…`,
`subtype: …`); `ANONYMIZED.json` counts them as "account number". At the source, the `protobuf_decoded` event and the
sensor probe no longer write `subtype` at all (raw logs included) and note `accountEcho` instead. New test with a
fictitious number. See [logs and data](docs/features/logs-and-data.md#anonymized-export).

**Failed map reading shown until the next one, and navigation messages logged** ([DumbyLuba#3](https://github.com/cleborgne-pro/DumbyLuba/issues/3)).
A LUBA 1 map reading failed after 25 s ("Map incomplete: map element list not received after 5 requests") but the
user only saw "Reading…": the reason went to the transient status line. It now stays as a warning note in the
*No map on this phone* panel, under the **MY MAP** card and in the **Map** sheet, with **Retry the reading**, until
the next reading, a new connection or the link closing. When not a single navigation message came during the reading
the reason says that the robot did not answer ("no answer from the robot (map element list requested 5 times, no
navigation message received)"). The log adds the navigation receiver and the gateway flag to `map_start`, the first
navigation message of each kind of the reading (`map_nav_rx`), every one the reading does not handle
(`map_nav_unhandled`: sub-message name, sender, receiver, attribute; never its content; at most 40), and the counts
per kind in `map_hash_list_failed`, `map_incomplete` and `map_timeout`. New tests in `MapTransferTest` and on the test
bench (failure kept 60 s, cleared by a new reading). See [map](docs/features/map.md#loading-a-map).

**Mammotion account: device page logged, robot on the older Aliyun cloud explained** ([DumbyLuba#3](https://github.com/cleborgne-pro/DumbyLuba/issues/3)).
"No device in the account" meant an empty `records` list from `/v1/user/device/page` (HTTP 200), not a filtering,
and an error "Mammotion HTTP/API 40400" could not be tied to an endpoint. The device page is now logged
(`cloud_device_page`: IoT domain, HTTP status, API `code`, `total`, number of records, refused or not), and every cloud
error names its endpoint path, never its query: "Mammotion HTTP/API 40400 (/v1/user/device/page)", "code 500
(/device-server/v1/device/work-report/page)". When the page is empty, the app reads once, read-only, the account's
owned devices (`GET https://domestic.mammotion.com/device-server/v1/device/list`, same Bearer token, `Client-Id` and
`Client-Type: 1`, reply `data` = list of devices, as PyMammotion `get_user_device_list`) and logs them anonymously
(`cloud_device_list`: count, devices missing from the page, product key prefixes, model words, short name prefixes).
A robot listed there but not on the page is bound to Mammotion's older Aliyun cloud, which that page does not list
(PyMammotion), and the status says "Your LUBA is on Mammotion's older cloud (Aliyun), which this app does not support
yet; Bluetooth control still works." instead of "No device in the account"; RTK stations and pool cleaners do not
count, and a failed read keeps the former status. New tests with fictitious replies (`CloudOwnedDevicesTest`, two
account scenarios). Not checked against the real account of the issue. See
[Mammotion account](docs/features/mammotion-account.md).

**Contact at the border of the zone: back-off and resume, and a proportionate bypass.** Request of 2026-10-28:
"sometimes the robot is dragged near the limit, leaves its line, bumps into the limit, detects an obstacle and bypasses
it; it should just back off and resume". Every contact during a route is now classified on the Fold from the stopped
pose (`simulation/EdgeContact.kt`, same rule for the local tracking, both gateways and the obstacle simulation).
**Limit**: collision lock (self-check 25) without a contact code with bumper and lift bits clear and the robot centre
beyond the zones or less than 35 cm inside them, or a bumper code with the front edge between 15 cm inside and 40 cm
beyond the drawn border, heading within 75° of it and a drift of at least 8 cm towards it. The robot backs off at
least 30 cm under the lock, waits for the lock to clear and rejoins the same route with the blade-stopped link of a
trajectory exit: no estimated obstacle, no bypass (the 8 bypasses are untouched), no photo, no obstacle proposal,
event `route_edge_contact`, "Bumper contact" in the task history, and the contact recorded on receipt is re-typed
**Border contact** on the map (heatmap only, never a presumed obstacle). A second limit contact within 1.5 m is an
object, and so is a limit contact within 1.5 m of an obstacle estimated earlier in the mission (an Enfer replay
resumed through a 52 m blade-stopped link around it; now three short repairs of 0.8 to 1.6 m); at most 4 per mission;
without any back-off, or when the resume link would exceed 2 m, the obstacle path applies as before; a lock at a
no-go zone still stops. **Object at the border** (front edge at most 60 cm inside): obstacle path with an estimated margin of 0.2 m
instead of 0.3 m. **Detour budget**: after a contact on a cutting pass, a repair whose links exceed
`max(15 m, 3 × cutting skipped)` defers the segment to the end of the mowing when progress is saved (the repair is
kept otherwise, for a transit contact, or if the deferral cannot be routed). On 2026-10-28 the wood pile at the border
of a 2 m corridor cost 79.2 m of links for 14.1 m skipped; the synthetic replay of that corridor goes from 66.2 m to
9.3 m of links with the 0.2 m margin. Bumper and lift bits, the 30 cm deviation stop and the envelope are unchanged;
the pivot tolerance in narrow corridors (B3) and a better estimate for a hedge met in transit (52.8 m kept) stay open.
New tests: `EdgeContactTest`, `EdgeObjectBypassTest`, and cases in `DriftRecoveryTest`, `DifficultiesTest` and
`ObstacleEncounterSimulationTest`. See [border contact](docs/features/obstacles.md#contact-at-the-border-of-the-zone)
and the [plan](docs/TRACKING_TURNS_AND_BORDER_CONTACTS.md). Not tried on the robot yet.

**Curves and rolling U-turns followed along the tangent, without pivots and faster.** Request of 2026-10-28: "improve
the tracking of the computed route further, especially turns and manoeuvres"; that day the rolling U-turns ran at
0.07 m/s, 14 to 15 s each, with 25 cm at the exit. In a curve the tracking now steers along the tangent of the route
at the nearest point (the followed edge ran up to 15 cm ahead on the 2.4 cm edges of an arc, so the 25 cm chord led
the tangent by about 25° and the robot cut inside, then pivoted 3 to 4 times per U), commands the rotation of the curve
directly (feed-forward, curvature 0.25 s ahead), drives the curve at 60 % of the rotation of the speed setting (22 °/s
at most, × 0.7 while the gain is not calibrated) instead of 30 %, pivots inside a curve only beyond 40°, and holds the
curve speed 30 cm after it then speeds up over 50 cm. Only arcs of short edges (under 15 cm) are tracked this way:
straight passes are unchanged (bit for bit) and the bends of polygonal paths, such as the map sync outlines, keep the
former tracking. Mirrored line by
line in the ESP32 gateway (`gw_follow.cpp`, parity vectors in `test_follow`, firmware `gateway-0.5.1`); the Redmi
gateway shares `PathFollower`. Execution bench at 63 %: 13.5 → 9.3 s per rolling U on Potager, deviation p90
17.5 → 3.4 cm, max 19 → 5 cm, 3 → 0 pivots per U; the target of 0.65 × the duration is not reached (0.67 to 0.86
depending on route and speed, the exit costs about 2 s). Whole missions (175 per speed): interrupted 0 / 0 / 3 at
30 / 50 / 100 % as before, mean maximum deviation 0.177 / 0.178 / 0.209 → 0.114 / 0.131 / 0.186 m, durations −0.3 to
−1.7 %. The Turn Optimizer plans curves with the same speed (`PathFollower.curveSpeed`): a rolling U costs
12.8 s against 16.8 s for the pivots at 0.3 m/s, Fast picks it when the passes are 0.7 m apart, Lawn friendly prefers
the rounded loop to two pivots between neighbouring passes, and the Zamboni of Aire de jeux at 0° finds its order. New
logs `route_manoeuvres` (U-turns, loops and curves of the route with their planned duration) and `route_curve_stats`
(duration, median speed and largest deviation of each one, Fold tracking and gateways). Safety thresholds unchanged.
New tests: `RouteManoeuvresTest`, cases in `PathFollowerTest` and `TurnOptimizerTest`, U checks in
`RollingTurnExecutionTest`, opt-in bench `TurnExecutionProfileTest`. See
[TRACKING_EXECUTION.md](docs/TRACKING_EXECUTION.md#curves-tangent-reference-and-feed-forward-2026-10-28) and the
[plan](docs/TRACKING_TURNS_AND_BORDER_CONTACTS.md). Not tried on the robot yet.

**Checks and test runs**: sessions running their full suite at the same time loaded the 10 cores up to 43 and made every test up to four times slower. A test run now waits for a test slot shared by every worktree of the machine (`-PtestSlots=N`) instead of competing for the processor; `tools/check.sh quick` also leaves out the Zamboni, orientation, spiral, start transit and turn style sweeps (about 80 % of the test time), which `tools/check.sh planner` runs on their own; `tools/check.sh` uses the Fold variant like `tools/deploy.sh` (one variant compiled and tested instead of two); the Gradle build cache is on, so a new worktree reuses what was already compiled and tested. The gateway tests that waited 4 to 8 real seconds now wait up to 15 to 30 (no cost when they pass), and the robot bench also waits for the route preparation threads before advancing its virtual time; both failed on a loaded machine.

**Shorter planner sweeps and selective deployment tests**: `tools/deploy.sh` runs the planner sweeps on the reference map only when the branch touches the planner (`map/`, `planning/`, `simulation/`, `obstacles/`, test resources, build files; `DEPLOY_FULL_TESTS=1` forces them). The reference map check is split by mode (`ReferenceMapPlannerZamboniSpiralTest` for Zamboni and Spiral) and the Zamboni spacing sweeps get their own class (`ZamboniQaSpacingTest`), so that the two test processes share them. Fewer redundant cases, every zone and every dimension kept: the mixed border/no-go passes (2/4, 4/2) at 25 cm only, the Zamboni determinism checked at 25 cm and on the first session, the Zamboni manual angles of the QA reduced to 0° and 151° (every 15° stays in `ZamboniManualAngleReproTest`). The robot bench watchers read every event logged since their previous tick (`RobotBench.newEvents`) instead of the last 20 or 40: on a loaded machine more lines came between two ticks and `RobotBleBlockageTest` missed the "route repaired" event of a bypass that had taken place.

**Faster quick checks and builds**: the event log keeps its current part open between lines and reads the free disk space every 256 KB instead of opening the file, its external copy and the file system statistics for each line; the robot bench waited for this writer during more than half of its tests (`RobotBle*` classes 129 s → 73 s, also less work on the phone). Without the planner sweeps (`-PlubaQuickTests`: `tools/check.sh quick`, deployments that leave the planner alone) the tests run in four processes instead of two, their longest classes waiting in real time: 5:04 → 2:58 for the quick tests. The Dalvik register check of the Fold APK is up to date while the APK is unchanged (an up-to-date build: 14 s → 0.8 s) and, when it runs, skips the library dex files and the disassembly (11 s → 1.7 s, same methods and counts).

Version 1.18.0 (188): **adaptive speed, return lanes to the base and return on confirmed rain**. Routes computed
without a button, a zone painted from Mow, shorter resumes after a trajectory exit, live camera and robot error labels
working again in the published app, robots on Mammotion's older Aliyun cloud, a full log that no longer stops the
robot, and ESP32 gateway firmware gateway-0.6.0 (battery level, start reason and journal, Gateway restarted alert).

**Faster builds and deployments**: the Fold variant no longer runs the "lint vital" analysis that Android runs on every assembly of a non-debuggable variant; it took 30 s for a one-line change and slowed the dexing running next to it (assembly 55 s → 11 to 14 s, `tools/check.sh quick` included), while `tools/deploy.sh` and `tools/check.sh full` keep the complete `lintFold`, which reports every fatal issue; the release variant keeps it. Lint no longer analyses the unit test sources (1 min 14 s of CPU at each deployment, competing with the tests): deployment without the planner sweeps 4:51 → 4:02 on a loaded machine. `tools/deploy.sh` starts the new ADB session before the build, so the wireless devices reconnect while Gradle works (no extra 3 s wait when they are already back), and installs every device at the same time, each output line prefixed with its serial number (the Redmi gateway spends about 65 s in dex2oat).

**Zamboni along slanted borders**: most Zamboni U-turns stayed pivots along slanted or curved borders, since a rolling U-turn was only tried with both passes shortened alike, which leaves the shortened parts unmowed where the pass ends are staggered. Zamboni now also computes an oblique U-turn: the longer pass is shortened more (2 × 0.35 m × stagger / distance between the passes), so that the straight part of the U runs along the border within the pass ends, checked like the passes. The acute corner by the longer end, which a 0.35 m arc cannot reach, is left unswept up to 0.3 m of pass (about 0.06 m² per U-turn at 30°) and counted in the cost of the order; passes shorter than 1.5 m once shortened keep the pivots, and a route left without a safe order by them is computed without them. Reference map at 25 cm: U-turns without pivot in the regular cells 38 → 69 %, pivots ×0.81 → ×0.59 of Zigzag, wear ×0.94 → ×0.86, coverage within 0.15 point of Zigzag, missions −3.9 to +0.7 %, mowed part after a stop more in one piece (0.89 → 0.92); a user's lawn with a long slanted side: 25 of 68 → 52 of 71 on its main zone (coverage 99.99 → 99.85 %, mission −1.0 %). Other modes unchanged. It replaces the turn band setting added earlier in this version (perimeter loops along the boundary), which cost up to 1.2 point of surface and up to 15 % of mission time. See [Zamboni](docs/features/mowing-preparation.md#zamboni-experimental) and [ENGINE.md](docs/path-planning/ENGINE.md#oblique-u-turns). New tests: `TurnOptimizerTest` (oblique U), `CoveragePlannerTest` (rectangle at 30°), tighter bounds in `ZamboniReferenceTest`.

**Repository audit (2026-10-30)**: the tooling, build, security and diagnostics recommendations are applied. Tooling: a version catalog (`gradle/libs.versions.toml`) with Renovate, ktlint with a reduced rule set and `.editorconfig`, and a GitLab CI pipeline (lint, quick tests, home server, relay web page). Build: the published release is minified and resource-shrunk (R8 keep rules in `app/proguard-rules.pro`), and both `tools/publication/export-public.sh --verifier` and `tools/publication/release.sh` build, test and lint the release variant; test slots are shared by worktrees and derived from the cores; Gradle runs projects in parallel with the configuration cache. Performance: the Compose compiler knows the UI lists and maps are stable, and a property test checks that every published route stays inside the free area on random maps. Time is injected: `Clock.now()`/`Clock.elapsed()` replace the scattered `System.currentTimeMillis()`/`SystemClock.elapsedRealtime()` calls of the business logic, so a test drives time instead of sleeping. Security: the Agora Web SDK is vendored under a Content Security Policy that refuses remote scripts, the obstacle-photo bridge bounds its base64 payload, plain HTTP is limited to the local network (runtime `LocalNetwork` guard for the gateway and the home server, external domains refuse cleartext), and the home server binds to loopback unless `--lan` is given. Diagnostics: the Service screen aggregates the launch's STOP requests, failures, link losses and average route preparation from the event log; `WRITE_SECURE_SETTINGS` and the local-network threat model are documented in `SECURITY.md`. The dated reports are indexed in `docs/README.md`, and the instrumentation runner (`PlannerDeviceBenchmark`) is documented in `CONTRIBUTING.md`. The remaining structural work (splitting the 7 800-line `RobotBle` into its six collaborators, per-domain UI flows, a Baseline Profile, replacing the unmaintained Paho MQTT client) is tracked in the audit.

**Readability and test guard rails**: the 663 inline fully-qualified names of the main sources (`fr.luba.poc.planning.RoutePlanning.coverage(…)`) are plain imports again, in 110 files; ktlint cannot rewrite them on its own, so the rule is stated in `CONTRIBUTING.md`. `BilingualTextGuardTest` fails the build when a French literal is assigned directly to a shown text, or when the English argument of `tr()` carries an accent: the bilingual rule of `CONTRIBUTING.md` now has a test instead of relying on review. JVM tests bound their timeout to 15 minutes (the reference sweeps went from 30 and 60 minutes), so a hung test fails the run instead of holding the machine for an hour. The home-server macOS installer starts the service with `--lan` (the new loopback default would otherwise make the phones unable to reach it) and its test checks the flag.

**Audit follow-up, targeted fixes**: the Mammotion account MQTT connection no longer uses Eclipse Paho (unmaintained since 2019): `MqttSubscriber` is a minimal MQTT 3.1.1 subscriber written for the only use the app has (TLS with SNI and host-name check, user name and password, clean session, QoS 0 subscriptions, reception at any QoS with the required acknowledgements, keep-alive pings, broker silent for 1.5 periods = connection lost); it never publishes, the cloud stays read-only for the robot. It is tested byte by byte against a scripted broker (`MqttSubscriberTest`); the connection to the real Mammotion broker is still to be checked from the Account screen. The non-null assertions (`!!`) of the command and link paths are gone: the Follow/Mow buttons of the simulation read the route once and do nothing if it was cleared meanwhile, the gateway STOP and confirmed writes keep their confirmation queues instead of re-reading a nullable field, the cloud return and update trackers no longer assert their state. A background link service that Android refuses to start or stop is now written to the event log instead of being ignored. Home server: each database connection runs one explicit transaction (autocommit driver mode, `BEGIN`/`COMMIT`, rollback on any error), the snapshot ingestion takes the write lock with `BEGIN IMMEDIATE` before reading, and the schema is created statement by statement.

**Robot model split and code guidelines**: `RobotBle`, the view model of the connected robot, went from 7 756 to 2 190 lines. It keeps the link, the command queue and its `send()` barrier, the stop and the shared state; each activity moved, unchanged, into a collaborator of its own (route missions, moves and navigation tests, recovery after a stop, safety tests, blades, manual driving, frontal border test, firmware mowing observation, diagnostic campaign, alerts, task history, difficulties, obstacle photo, sensor probe, signal surveys, calibration). Screens keep calling `RobotBle`, whose public functions delegate in one line. The app shell (navigation bar, STOP bar, keep-screen-on, background search) now follows `RobotShellUi`, a projection of the robot state without the telemetry, and only the page content follows the full state: the shell no longer recomposes at every position (5 Hz while a route is tracked). New [code guidelines](docs/CODE_GUIDELINES.md) describe this structure and the Kotlin, size and test rules; `CodeGuardrailsTest` enforces the mechanical ones (no empty `catch`, no `System.currentTimeMillis()` outside `Clock`, no `GlobalScope`, no inline `fr.luba.poc.x.Y`, `!!` and `Thread.sleep` counts and large file sizes that may only go down, new files under 800 lines). No behaviour change intended: the full quick suite passes, the split itself was not tried on the robot.

**Presumed obstacles on the map**: presumed obstacles (repeated or recent bumper contacts) avoided by route preparation
appeared in the mowing preview but not on the map when the Obstacles layer was off, and tapping one only opened its
nearest contact. They are now drawn and tappable whenever routes avoid them, and open their own card: contacts, last
contact, latest contact (photo), exclusion size prefilled with the estimate, **Dismiss** or **Save the obstacle** at
its center, then edited like any saved obstacle. New tests in `ObstacleSelectionTest`.

**Live camera playing again**: since the repository audit of 2026-10-30, the camera stayed on "Video SDK missing" and
no stream ever showed (live view, Camera page, obstacle photo). The vendored Agora SDK is referenced relative to the
player page, whose HTTPS origin (`appassets.androidplatform.net`) is not a real host: nothing served it, so the SDK
never loaded. The WebView now serves the files of `assets/camera` under that origin (and only them). The page's
Content Security Policy also blocked the stream once the SDK loaded: Agora edge servers listen on their own ports
(`wss://<ip>.edge.agora.io:<port>`, refused without `:*`), its fallback domains (`*.sd-rtn.com`) and its blob worker
were missing. See [CAMERA.md](docs/CAMERA.md). Tests: `CameraControllerTest`.

**Shorter quick checks**: the quick tests (`tools/check.sh quick`, deployments that do not touch the planner) take about 2 minutes instead of 3 min 20 s (121 to 125 s of test run instead of 195 to 202 s, measured one after the other on 2026-10-31). The reference-map tests of 3.5 s or more that only use the map, planning and simulation packages (`FastPipelineTest`, `OptimizedModeTest`, `ObstacleBypassTest`…, 170 of the 600 s of test classes) join the planner sweeps: they run in `tools/check.sh planner` and `full`, and in every deployment that touches the planner. That only pays off because the real-time classes stopped holding a test process: the gateway autonomy tests run their methods at the same time (`ConcurrentMethods`; `GatewayAutonomyTest` 114 s → 34 s), and the robot bench no longer reads the stack of every worker every 2 ms (30 000 JVM safepoints a second, which also stopped the route computations it was waiting for) nor sleeps 2 to 5 ms between two checks, which macOS stretches to 11 to 36 ms outside an interactive app (`RobotBleIncidentsTest` 40 s → 15 s, `RobotBleTonteTest` 36 s → 11 s run alone). The bench now also waits for coroutines dispatched but not started yet and for any app code computing in the background, so faster virtual steps do not run ahead of a route repair on a loaded machine.

**Build outputs out of the Spotlight index**: Gradle writes to `build.noindex/` (`app/build.noindex/` for the APK, test results and reports) and the Kotlin compiler state to `.kotlin.noindex/`, instead of `build/` and `.kotlin/`. Spotlight skips any folder whose name ends in `.noindex`; it was indexing the thousands of class, dex and test result files of every build (`mds` at 40 to 55 % of a core during the test runs of 2026-10-31), in every session worktree. No exclusion to set by hand on each machine. Scripts, CI artifacts and documented commands use the new paths; the publication scripts also clean the old ones. `~/.gradle` and the project `.gradle/` stay indexed: add them to Spotlight's privacy list if needed.

**Maintainability pass (2026-10-31)**: the code rules of [CODE_GUIDELINES.md](docs/CODE_GUIDELINES.md) are applied
beyond the planner. Non-null assertions (`!!`) go from 70 to 31: the remaining ones are all in planner files
(`planning/`, `CoveragePlanner`, sweeps, `simulation/`), to be removed with the next planner change and its
reference map sweeps. They give way to local values that the compiler can check (rain decision, map editors,
gateway panel, replay, alert deduplication), `?:` fallbacks and `checkNotNull` with a reason; the cut height check
written three times becomes `CutHeightRange.requireHeight`. The map correction editor (926 lines) leaves its panels
to `MapCorrectionPanels.kt` and falls under the 800-line limit. `RobotBle.receive` (248 lines) now lists one named
handler per domain, in the same order; the BLE map reading moves to its own collaborator `RobotMapReader`, and the
telemetry quality counters of the diagnostic campaign to `TelemetryStats`, which owns them (nine fields of `RobotBle`
written by `DiagnosticCampaign` before); `RobotBle` goes from 2 190 to 2 128 lines. `CodeGuardrailsTest` now also
checks the function size rule (150 lines for a new function, ceilings for the eleven longer ones). One change seen
in the log only: a failure to cache the base read from the robot is logged (`map_cache_error`) instead of ignored.
The mowing history, zone directions and task track files, and their writer coroutines, move from `RobotBle` to
`TaskHistoryRecorder`, their only user (`RobotBle`: 2 069 lines); a history or zone directions file that cannot be
written is now logged (`local_save_failed`) instead of ignored (test: `TaskHistoryFilesTest`). The two empty
`catch` blocks still tolerated in the planner say why the failure is ignored (comments only, reference map sweeps
run), so the empty catch rule has no exception left.

**Shorter end-of-session checks and publications**: the planner sweeps on the reference map are a Gradle task of
their own (`testFoldPlannerSweeps`, `testReleasePlannerSweeps`) instead of a filter of the unit test task, so a full
suite after a quick check only adds the sweeps instead of running the 2 200 other tests again. `tools/check.sh auto`
is the check of deployments and of `.agentdeck/session-check.sh` (new, run by `session.sh finish` after the rebase):
a branch rebased on `main` then deployed passes the finish check with every task up to date. A version bump in
`app/build.gradle.kts` no longer counts as a planner change. Publication: `release.sh` no longer runs the unit
tests again on the tree that `export-public.sh --verifier` already tested, builds the ESP32 firmware while Gradle
builds the APK, keeps PlatformIO (about 7 GB of pioarduino packages) in a persistent cache instead of a temporary
folder, pins `pioarduino` 6.2.0 in the platform's own Python environment (it installed 6.2.0.post1, which the
platform then refused after a 7-minute build) and runs esptool from that environment; both scripts keep the Gradle
daemon. On a dry run with a warm cache, `release.sh` takes 40 s instead of about 10 minutes. `.agentdeck/session-bootstrap.sh` copies `local.properties` into new
session worktrees.

**Imports instead of inline library names**: 340 inline fully-qualified library class names (`kotlinx.coroutines.Dispatchers.IO`,
`android.os.Build.VERSION.SDK_INT`, `java.util.Base64`…) in 91 files, and 179 function calls (`kotlin.math.abs(…)`,
`kotlinx.coroutines.withContext(…)`) in 63 files, become imports. The 56 left are in `MainActivity.kt` (changed by
another session at the time) or clash with a project or local name (`Color`, `delay`); `CodeGuardrailsTest` keeps them
as a ceiling that may only go down. File size ceilings no longer count import lines, so that importing a name never
counts as growth. No behaviour change.

**Gateway panel split by role**: `GatewayPanel` (216 lines) keeps the role choice and the gateway option of the pilot,
and hands the rest to `GatewaySideGroups` (this phone is the gateway) and `PilotSideGroups` (pairing, gateways on the
Wi-Fi, connection, routes, updates), which share the settings and the last message through `GatewayPanelState`. The
moved code is unchanged; `GatewayPanelTest` checks the groups of each role and the shared settings, before and after
the split. No visible change.

**Camera host split by concern**: `CameraHost` (279 lines) keeps the player creation and the thumbnail, and calls
`StreamStartEffects` (player loading, channel join, first frame timeouts, 4G refresh), `ObstaclePhotoEffects`,
`LiveCameraEffects` (live view supervision, background cut) and `FrozenFrameWatchdog`, in the same order. The effects
are moved unchanged; every state they read during composition is Compose state, so each part still recomposes when
it should. `CameraHostTest` (obstacle photo without an account, live view blocked reason) passes before and after.

**ESP32 gateway battery level on the T-Call**: the level no longer reads 100 % for hours then falls to 0 in a few steps. The four LEDs of the IP5306 are spread inside the current step from the time spent in it (`gw_battery_steps`): never outside the raw step, 90 % of the step at most so the gauge still announces the next one, 5 % at least while a LED is lit so the cutting rule (4 % or less) triggers where it did. The duration of each step is learned across discharges and kept in non-volatile memory; with external power the raw step is reported. `/status` adds `power.level_step` (raw step). 12 native tests (`test_battery_steps`); firmware not built nor tried on the board in this session.

**ESP32 gateway**: `/status` and the boot line on the console give the reason of the last start (`reset_reason`: power on, software restart, crash, watchdog, brownout, reset button), to tell a crash from a supply that sags when the board restarts by itself.

**ESP32 gateway journal**: `http://dumbyluba-esp32.local/log` (or `log` on the console) tells afterwards why the board stopped or restarted by itself on the robot, without a console. The last 8 starts with their reason and how the run before each one ended (duration, last seen, battery level, battery or external power, Wi-Fi, robot, lowest internal heap), kept in non-volatile memory so a battery that ran out still shows; the last console lines of the previous run (gateway lines, NimBLE and ESP-IDF log, ROM output), 4 KB kept in RTC memory through a crash, a watchdog or a restart. The code, the pairing link and the access point password stay on the console only. Serial `crash` command to check it. Tried on the T-Call: software restart, deliberate crash, reset through EN; 10 native tests (`test_journal`).

**Compose tests run again in every check**: the 63 Compose tests of 16 classes (map, preview settings, history, camera,
gateway panel, map sync, manual recording…) were skipped by `tools/check.sh`, the deployments and the CI since these
moved to the fold variant on 2026-10-29: they only ran in debug, the only variant with the test activity. They now
declare that activity to Robolectric (`withComposeTestActivity`) and run on any variant; `CodeGuardrailsTest` refuses a
test skipped by build type. Run again, they all pass after the splits of 2026-10-31, except `DrivenRecordPageLayoutTest`
when a camera test ran before it in the same process (blocking reason left in `LiveCamera`): it now sets it. No app change.

**Updates row on a development build**: on a development build (fr.luba.poc, Fold), Me → About → Updates showed the
newer published version but a tap only checked GitHub again, so nothing seemed to happen. When the published release is
newer than the installed version, the row now opens its release page, and says that the published app is a separate app
installing next to the development build (its own data). An app missing to open the page is now reported instead of
ignored. Fix of 2026-10-24 left on its branch, brought onto the current code.

**Android lint without warnings**: the 101 warnings and 39 hints of `lintFold` are fixed. Compose number states without
boxing (39), preferences written with core-ktx `edit { }` and `toUri()` (57; the four writes whose result is checked go
through `commitNow { }`), `Modifier` first among the optional parameters of the shared components (304 calls name the
moved argument), a single adaptive icon file with its monochrome mask (`mipmap-anydpi`), robot photos in
`drawable-mdpi` (same density as before, so the same size on screen), explicit backup rules for Android 12 and later
(no cloud backup, as before). The deliberate cases say why where they are: cleartext on the local network, the splash
icon and the illustration at their size, objects that hold only the application context, a cheap free space check.
Dependency versions are left to Renovate (`app/lint.xml`). A new lint warning now fails the check
(`warningsAsErrors`). No behaviour change.

**Imports in MainActivity**: the 38 inline library names left in `MainActivity.kt` (`android.content.Intent`,
`androidx.compose.ui.window.Dialog`, `kotlinx.coroutines.delay(…)`…) become imports. 17 remain in the app, all clashing
with another name in their file (`Color` of Android and of Compose, a local `delay`) or inside a string (permission
and broadcast names); `CodeGuardrailsTest` lowers its ceiling from 56 to 17. No behaviour change.

**Robots on Mammotion's older Aliyun cloud** ([DumbyLuba#3](https://github.com/cleborgne-pro/DumbyLuba/issues/3)): the robots sold before 2025, LUBA 1 among them, stay bound to Mammotion's former cloud run by Aliyun, which the device page of the Mammotion cloud does not list; such an account showed "No device in the account", then "Your LUBA is on Mammotion's older cloud (Aliyun), which this app does not support yet". When that page is empty, the app now signs in to the Aliyun cloud from the Mammotion session, as PyMammotion does (authorization code, region of the account's country, open account sign-in, app identity of the phone, IoT session; every request carries the Aliyun API gateway signature, region endpoints accepted only under `aliyuncs.com`), lists its robots ("1 LUBA in the account (older Aliyun cloud)") and reads them like the others: map, position, battery, details and native return go through Aliyun's `thing/service/invoke` behind the same `CloudReadOnly` barrier, the answers arrive on the Aliyun MQTT broker (TLS trusting only the Aliyun IoT and GlobalSign roots, account bind with the IoT token, the only message the app publishes, to the broker and not to the robot). Shares are never accepted, nothing is bound or unbound; "account in use by another session" (bind 2152) asks to close the Mammotion app. When the Aliyun cloud cannot be reached, the status gives the reason and asks for the diagnostics export; the log keeps each request of the chain (path, domain, HTTP and API codes), the robots found and the bind code, never a token, a code or an identifier. Checked against a simulated cloud and vectors of the reference signatures (`AliyunSignatureTest`, `AliyunCloudTest`, `AliyunBrokerTest`, new cases in `CloudViewModelTest` and `MqttSubscriberTest`); not tried on a real LUBA 1 yet. See [Older Aliyun cloud](docs/features/mammotion-account.md#older-aliyun-cloud).

**Robot error labels in the published app**: since the published APK is minified (2026-10-30), R8 moved `RobotErrorCatalog` to another package, where the table of the 664 Mammotion codes, looked up next to the class, was no longer found: every robot error showed "code not in the Mammotion table", without advice, in the unknown category (only lift and bumper codes kept theirs). The table is now loaded by absolute path, checked in the minified APK. The development (Fold) build, not minified, was not affected. Same fix for the Aliyun root certificates added in this version. New test in `RobotErrorCatalogTest`.

**Shorter resume after a trajectory exit**: once the robot had strayed from its route (deviation beyond 30 cm, chassis
outside the safe corridor, border contact), the blades-off link always went back to the route level with the
interrupted spot whenever that link was safe. A robot 30 cm beside its pass made two pivots of about 90° to come back
sideways next to itself, and a robot that went past the end of its pass turned round to drive back to the corner, then
made the U-turn. Entries up to 1 m further on now compete on their cost (`DriftRecovery.rejoinSeconds`: driving and
pivot time of the link at the robot's measured pivot rate and stop time, minus the stretch of the route it skips, plus
2 s per skipped cutting metre): the robot meets its pass about 1 m further on with a slight angle, or heads straight
for the next pass. Entries further on (up to 4 m) are still only used when none of these is safe; repeated exits at
the same spot still rejoin at least 1 m further each time. Same rule on the Fold, for the gateway's resumes and in the
obstacle simulation.

**Disturbance bench**: `DisturbanceBenchTest` plays a garden-sized route with the actual mowing tracking on disturbed ground (cross-slope, slope towards the border, pivot slide, wheel held by a branch, wet patch, wheels spinning on a branch or a root, RTK degraded under a tree, branch lying across a pass) and measures how the mission ends and how far the chassis goes beyond the drawn border; `SimulatedRobot` gains a ground model (traction, drift, yaw) and the obstacle simulation a free outline and a position noise that depends on the place. The obstacle simulation now handles a presumed blockage (wheels turning without moving for 3 s) like real mowing, with an estimated obstacle in front of the robot, a back-off and a bypass, instead of ending the mission. The seven points the bench found (degraded RTK stops the mission, no recovery from a drift out of the border loop, symmetric tolerance next to the border, pivots of the border loop sweeping 11-13 cm beyond it on flat ground, steady cross-slope, creeping uphill read as a blockage, a branch that lets go still costing a bypass) are listed in [DISTURBANCE_BENCH.md](docs/DISTURBANCE_BENCH.md).

**Paint a zone from Mow**: painting the part of a lawn to mow is now chosen in Map → **Mow**, at the zone choice: **Whole zones** / **Paint a zone** at the top of the panel, then **Paint / Erase / Move**, brush size, undo and clear right on the map (one finger paints, two fingers move the view), the retained area outlined in orange ("33.2 m² outside no-go zones · 1 painted zone"). **Next** opens the usual task: the painted pieces are its zones ("1. Painted zone 1"), with every mode and setting, the route preview, the simulation, the start and the resume ("Partial mowing interrupted"); the route is still prepared and checked on the unchanged robot map, blades kept running inside the painted pieces, 80 % minimum coverage. A start chosen in the preview is not saved for a painted zone. The Service → **Trial mowing (painted zone)** page leaves the Service summary: renamed **Finishing the gaps**, it only hosts the finishing opened from a mowing report. Before, the map gestures and the path of the move to a point leave `MapScreenContent` (`MapGestures.kt`, `PointPlanEffect`), without behaviour change. New tests in `PaintedZoneTest` and `MapPaintedZoneTest`. See [Paint a zone](docs/features/mowing-preparation.md#paint-a-zone).

**Adaptive speed and narrow passages**: the travel speed becomes a ceiling, lowered where precision matters more than
pace. Narrow passages (the robot centre cannot keep 50 cm from both sides) and the transit band of a **Danger** border
portion are driven at 60 % of it, the difficult areas of the difficulty heatmap (repeated contacts, slides, blockages)
at 70 % (precision mode), and the RTK solution counts live: 60 % in float, 50 % in single, without RTK or without an RTK
report for 10 s. The slowed stretches are computed with the route on its geometry, so a long transit edge is only
slowed where it crosses the area, from 50 cm before it; never below about 0.1 m/s (the LUBA 2 creeps below and a slope
reads as a blockage). Same rule for the tracking from the phone, the Redmi gateway and the ESP32 gateway: the stretches
travel with the route (optional trailing field of the leg, ignored by an older gateway); the simulation drives them at
the same speed and the route preview lists them ("Slower: 12 m (narrow passages 4 m, near Danger borders 8 m)").
Through a narrow passage, the transit now keeps to the middle instead of grazing one side at the safety margin: the
shortest path is searched in the passage shrunk by 30, 20, 12 or 6 cm, the widest that still connects within 50 cm or
5 % of extra length. Around the bend of a 95 cm passage, the robot centre passes 0.43 m from the inner corner instead
of 0.31 m. See [adaptive speed](docs/features/real-mowing.md#adaptive-speed). Tests: `AdaptiveSpeedTest`,
`NarrowPassageCentringTest`, `LegRunnerTest`, ESP32 `test_autonomy`. Not tried on the robot.

**Return lanes to the base**: the returns no longer all drive the same last metres in front of the base, where the
wheels wore a rut. They alternate between the direct return and four lanes through a point 3 m in front of the
approach point, shifted 0.8 or 1.6 m sideways; each lane costs its extra length, 4 m per use among the last 6 returns
to this base and 2 m per metre through a difficult area, and a lane more than 3 m (or 15 %) longer than the direct
return is not used. The lanes of the last 12 returns are kept per base between launches. Final return, recharge and
end-of-hours returns, **Recharge** and the return after a mowing finished during a recharge; same route checks as
before; the simulation keeps the direct return for its estimate. On a 20 × 14 m lawn, five returns from the same corner
used the five lanes, at most 1.2 m longer. See [return lanes](docs/features/real-mowing.md#return-lanes-to-the-base).
Tests: `ReturnLanesTest`. Not tried on the robot.

**Return to base on confirmed rain**: the rain decision can now act. With **Return to base on confirmed rain**
switched on (Service → Rain and weather → Settings; off by default, the radar thresholds are not calibrated on real
showers yet), confirmed rain stops a mowing like the end of the working hours: blades OFF, return along the recharge
route, official docking, progress kept. On the base the robot waits; stale weather is never taken for dry weather. The
mowing resumes by itself once the decision is back to dry (30 min without rain) and the robot has waited 30 min on the
base, at most twice per mowing, given up after 6 h or 3 refused resumes (then resume by hand). Monitoring, imminent
rain, an isolated echo or a forecast only raise the usual alert. See [rain return](docs/features/rain-and-weather.md#return-to-base-on-confirmed-rain).
Tests: `RainReturnTest`, `RobotBleRainReturnTest` (simulated robot: rain, return, wait, resume). Not tried on the robot.

**Switches for the smart features**: Map → **Mow** → **Task settings** → **Smart features** groups one switch per
optional feature, shared by all tasks and kept between launches: **Adaptive speed** (on by default; off, the travel
speed applies everywhere, RTK included, also on the Redmi and ESP32 gateways, which receive the switch with each route),
**Return lanes** (on by default; off, every return to the base is the direct one) and **Return to base on confirmed
rain** (off by default; the same switch as in Rain and weather, available once rain monitoring and the garden position
are set). The centring through narrow passages stays on (route computation). Tests: `AdaptiveSpeedTest`,
`ReturnLanesTest`, `LegRunnerTest`, `SmartFeaturesGroupTest`, ESP32 `test_autonomy`.

**Routes computed without a button**: the route is computed as soon as its page opens and again after every change,
the computation in progress being abandoned. Map → **Mow** → **Task settings**: computed on opening and about 0.4 s
after every change of a setting that shapes the route (zones, mode, direction, spacing, borders, heights, speed…); the
settings stay editable during a computation, the footer shows "Computing the route · stage" then "Route ready", and
**Route preview** shows the route (computed again after a failure); closing the task pages abandons a computation in
progress. A map, obstacle or base change during a computation no longer refuses the route with "Map changed:
recomputation required": the route of the new inputs is computed. Service → **Finishing the gaps** and **Border
following** lose their **Compute** button: the route is prepared on arrival, without waiting for the robot to be
connected (the Compute button required it, idle, and stayed greyed otherwise), and again after a change of the spacing
or offset, the obstacles or the start (robot charging or not); its stage or refusal shows just above **Mow**. The
finishing route was also dropped whenever the page map differed from the robot's ("Gaps or settings changed during
computation: compute again"). Tests: `MowDebugFinishingTest`, `MapPreviewSettingsTest`, `MapPreviewChainedSettingsTest`.

**A full log no longer stops the robot**: the Fold test of 2026-11-02 wrote 37 to 70 MB/h while connected, 84 % of it
raw received frames and the full text of the reports the robot sends every second; the 256 MB per launch would have
been reached after 4 to 6 h, and a full log sent a STOP, closed the link and refused every start until the app was
relaunched. Raw frames are now written only when their message fails to decode, and the four periodic messages (status
report, `systemUpdateBuf`, `bidire_comm_cmd`, Wi-Fi status) in full every 10 s (every minute when unchanged; each
report still gives its `telemetry` line), everything during a sensor capture: replayed on that log, 14 MB instead of
101 MB. Beyond 256 MB the oldest parts of the launch are deleted (the first one is kept), the logs of the earlier
launches are kept up to 256 MB together (they were never deleted), and on low disk space they are deleted before the
log gives up. The ADB copy keeps its latest parts instead of stopping at 96 MB, and the Mammotion account screen logs
in its own `cloud-` folders, so it no longer pushes robot launches out of the copy. See
[logs](docs/features/logs-and-data.md). Tests: `FrameLogFilterTest`, `LogRetentionTest`, `EventLogExportTest`.

**Mowing report of an interrupted mowing**: on the Fold on 2026-11-02 the report said "40 % longer than planned · 1
more recharge than planned" for a task whose estimate did include its recharge. The recharges due were counted as if
the recharge came at the end of the route, and the duration took a share of the planned charge while the actual
duration counted the whole one. The estimate up to the part mowed is now its run time plus the recharges it places
before that point, each with its whole charge; a mowing that recharged before that point without exceeding the
recharges of the whole estimate says "Recharged sooner than planned", and when the recharges differ the duration
verdict adds the deviation of the time off charge alone ("(driving +45 %)"). See
[mowing report](docs/features/mowing-history.md). Tests: `MowingHistoryTest`, `TaskHistoryTextTest`.

**Gateway restarted alert**: on 2026-11-02 the ESP32 gateway restarted on power cuts every few seconds (`power on`,
up 4 to 6 s at each answer), which only its `/log` page showed. It now sends each pilot that connects a `start` event
with its boot number, reset reason, uptime and the last state of the previous run (logged as `gateway_start`), and the
app raises a **Gateway restarted** warning when the boot number changed since its previous connection for a reason not
asked for (power cut, brownout, crash, watchdog). See [notifications](docs/features/notifications.md). Tests:
`GatewayStartReportTest`, ESP32 `pio run -e tcall` and `pio test -e native` (243 of 243). Gateway firmware to flash.

**Shorter wait before the gateway takes over**: on 2026-11-02 the robot stood still 2.1 s before the base exit and
2.6 s before the first tracking handed to the ESP32 gateway, the time to upload the guard surfaces and the route. A
route started on the base now sends them as soon as it starts, robot still docked; an upload in progress is awaited
rather than sent twice and a route equal to one already sent (a sub-list of the same edges, as for each cutting
height) is no longer sent again. Not tried on the robot. See [autonomous gateway](docs/AUTONOMOUS_GATEWAY.md). Tests:
`RemoteLegsUploadTest`.

**Weak gateway Wi-Fi advice**: when the robot itself receives the Wi-Fi at least 10 dB better at the same place, the
disconnection and reconnection messages point to the gateway's antenna and its place on the robot rather than to the
distance to the access point (2026-11-02: −70 dBm on the ESP32 against −56 dBm on the robot). See
[gateway](docs/features/gateway.md). Tests: `GatewayHealthStoreTest`.

Version 1.19.0 (189): **Zamboni U-turns along slanted borders and the older Aliyun cloud at its own pace**. Zamboni
blocks setting, narrow passages mowed, spiral from the centre starting at the centre, firmware updates that can be
turned off, and Aliyun commands paced to avoid HTTP 429.

**Older Aliyun cloud at its own pace**: on a LUBA 1 (DumbyLuba#3, 2026-11-02) the map reading stopped at once on
"Mammotion HTTP/API 429 (/thing/service/invoke)": the Aliyun API gateway refuses the pace the Mammotion cloud accepts
(three commands at once, then one a second and a keep-alive of two every 5 s). Aliyun commands are now sent one every
2 s at most, the keep-alive every 15 s, and a 429 pauses them 60 s (doubled at each 429 in a row, up to 240 s, as
PyMammotion) before the command is sent again, twice at most, the status saying "Aliyun cloud: too many requests, next
try in N s" instead of failing. Checked against a simulated cloud only. See
[Mammotion account](docs/features/mammotion-account.md#older-aliyun-cloud). Tests: `AliyunRateLimitTest`,
`AliyunCloudTest`.

**Firmware updates can be turned off**: **Offer firmware updates** (Me → Mammotion account → Software, on by default,
kept for every robot and after sign-out) shows the available version without the **Update to X** button and refuses
any start, for a firmware that must not be installed, such as one that needs a roof-mounted RTK base updated too
(DumbyLuba#3). A read-only model no longer shows an **Update to X** button that the start refused anyway: "Not
offered: read-only model, update its firmware from the Mammotion app". See
[Mammotion account](docs/features/mammotion-account.md). Tests: `CloudRobotActionsTest`, `CloudViewModelTest`.

**Spiral from the centre now starts at the centre**: from the edge and from the centre gave the same route in the
preview: the same rings driven the other way, and with *Borders first* the outer border lap came first in both, so the
route started at the same place on the boundary. From the centre the border laps now come after the spirals, which grow
out to them: the zone starts with the zigzag of its centre and ends on its edge. Aire de jeux still falls back to the
edge (no safe order from the centre, warned in the preview) and Figuier is mowed in zigzag in both directions. See
[spiral direction](docs/features/mowing-preparation.md#spiral-direction). Tests: `SpiralDirectionTest`,
`SpiralCentreResumeTest`.

**Zamboni along uneven borders: Zamboni blocks setting**: uneven borders and no-go zones cut a zone into blocks, and
the blocks under 8 passes (2 m at 25 cm) kept the zigzag, so a zone with bumpy borders got little or no Zamboni (Enfer
on the reference map: none). The new **Zamboni blocks** choice in Task settings (Zamboni only) sets the smallest block
ordered: Large (default, unchanged), Medium too (6 passes at 25 cm) or All (4 passes); a block is still kept in its
Zamboni order only where it costs no more than its zigzag. Reference map: blocks in Zamboni order Enfer 0 / 4 / 7, Fosse
5 / 10 / 15, Piscine 6 / 7 / 11; mission −3.3 to +5.0 %. See [Zamboni blocks](docs/features/mowing-preparation.md#zamboni-blocks).
Tests: `ZamboniBlocksTest`, `MowingTaskSettingsTest`.

**Narrow passages mowed**: Potager was under-mowed: its two passages to the upper parts were never mowed, only crossed
with the blades stopped. The coverage area and the border laps are rounded at the 43 cm pivot radius, so a passage
under about 1.5 m between two parts of a zone was left out, and not even counted as missing. Each such neck of a zone
on a recorded boundary now gets passes along it (rows crossing it in one straight line, chassis inside the zone with
the lap margin, one spacing apart at most), extended into the wide parts up to where the robot can pivot, in every
mowing mode, and the passage counts in the coverage. Reference map: only Potager changes, unmowed area 1.85 → 0.65 m²,
mission +3 to +6 %. Sharp corners and bent passages stay unmowed. See [narrow passages](docs/features/mowing-preparation.md#narrow-passages).
Tests: `NarrowPassagesTest`, `NarrowPassageReferenceTest`.

**Zamboni U-turns follow slanted borders**: along a border that is not square to the passes, Zamboni (especially with
Zamboni blocks All) kept pivoting, because a rolling U-turn had to stay inside the area of the passes, half a cut inside
the border lap, and did not fit there without leaving the corner unmowed. A rolling U-turn may now follow the border
into the band of the border lap, its chassis at the outer margin from the recorded boundary and the no-go zones, as the
lap itself. Where this would leave a zone without a safe link between its blocks, the route is computed without the
oblique U-turns. Measured at 25 cm: a side slanted 40°, 15 → 27 of 27 U-turns without pivot; reference map with Zamboni
blocks All, 178 of 300 → 216 of 312 U-turns without pivot, degrees pivoted −17 %, same mission duration and coverage;
default blocks, pivots ×0.59 → ×0.53 of Zigzag. Piscine now takes 59° instead of 75° (mission +1.4 %, mowed part less
continuous after a stop). Acute corners slanted more than about 40° still pivot. See
[U-turns along the border](docs/features/mowing-preparation.md#zamboni-experimental). Tests: `ZamboniSlantedBorderTest`,
`ZamboniDeadEndTest`.

**Lighter publication checks**: a `tools/check.sh` run that passes the planner sweeps records the sources they ran on
(`tools/planner-sweeps.sh`, version number left out), so the publication no longer runs them a second time on the same
sources; the publication runs its tests on 2 processes instead of 4 and reuses the gateway firmware files of the
previous release when the firmware did not change.

Version 1.19.1 (190): **Camera commands no longer stop the mowing through the gateway**.

**Camera commands through the gateway**: starting the mowing with the camera page
or its thumbnail open sent `CAMERA_VIDEO_ON` (`vi_switch=1`) through the gateway; its Wi-Fi round trip exceeded the 1.5 s
kept for setpoints, STOP and blades, and the mowing stopped at 0 % with "FAILED — GATT timeout (CAMERA_VIDEO_ON without
confirmation in 1.5 s), STOP possibly unavailable". Camera commands (`vi_switch`, `refresh_fpv`) move nothing: they now
get the 5 s of the link keep-alives through the gateway and are dropped if lost in a Wi-Fi outage. A direct Bluetooth
link keeps the strict 1.5 s. Test: `KeepaliveLossTest`.

Version 1.20.0 (191): **Headlamp switch**.

**Headlamp switch**: Camera page → Headlamp: "Light on" / "Light off" through the robot link (Bluetooth or
gateway), for the models with a headlamp (Yuka Mini request). Commands of PyMammotion `set_car_manual_light`
(`SetHeadlamp`, ids 1125 on / 1127 off, `lamp_power_ctrl` 2) and `get_car_light(1126)`; the page shows the robot's
answers (`set_lamp_rsp`, `get_lamp_rsp`) and the raw `headlamp_status` of the device report. The read-only policy
accepts only this manual switch (no automatic night mode, no brightness); like the camera commands, these writes do not
stop a mission through the gateway. Untested on a robot. Tests: `HeadlampTest`.

Version 1.20.1 (192): **Build warning removed, headlamp easier to find**. The headlamp switch moves from the bottom of
the Camera page to its own entry, Service → Robot → **Headlamp**, which stays available in local mode (the Camera page
is hidden there since the video needs the Mammotion account). The gateway battery "unknown" icon uses the auto-mirrored
`Icons.AutoMirrored.Rounded.BatteryUnknown` instead of the deprecated `Icons.Rounded.BatteryUnknown` (same icon,
mirrored in right-to-left languages).

Version 1.20.2 (193): **Headlamp button on the map**. The headlamp switch moves from Service → Robot → Headlamp to the
map's right side bar (under the layers button): a tap switches the light, the button turns green once the robot reports
it on; the state is read when the map opens. It needs the robot link (Bluetooth or gateway), not the Mammotion account,
so it also works in local mode. The Service entry and its page are removed.

Version 1.20.3 (194): **Gateway reachable again after a Wi-Fi access point switch**. The gateway phone on the robot
switched Wi-Fi access point and, once reconnected, no pilot could find it: its mDNS announcement had only been made when
the gateway started, so the pilot, with the old address saved, had nothing to find. The gateway now watches its Wi-Fi
(network and address): after a switch or a return of the Wi-Fi, it reopens the pilot listener and announces itself
again, and the pilot finds it at its new address. A listener that keeps failing is reopened instead of retried forever.
Only the gateway phone needs this version. Tests: `GatewayRelistenTest`, `GatewayServiceTest`.

Version 1.20.4 (195): **Map camera window reaches the left edge**. Once enlarged, the camera window on the map could be
dragged to the top and right edges but stopped about 56 dp short of the left one: its original margins (left of the
camera button, below the top bar) squeezed the drawn window while its bounds were computed at its full width. The window
is now measured at its own width and overflows those margins on the side opposite its anchor corner, so it can be moved
and enlarged up to every edge of the screen.

Version 1.21.0 (196): **Stale lifts ignored, optional resume after a brief lift**. A Yuka Mini 600 mowing the Area A
was stopped over and over by its lift and tilt sensors, and each resume waited for the user. Two causes. First, the
robot publishes its error history with its own date: tilts (-1004) that happened while it was stopped (unlocked by hand
on its buttons) arrived 2 to 25 s later and stopped the fresh resume, robot still. A lift dated before the tracking
started, with the robot not reporting itself lifted now, is now logged (`lift_stale`) and ignored, on the pilot and on
the gateway. Second, the lift sensor (-2801) tripped during pivots on uneven ground. A new switch, Smart features →
**Resume after a brief lift** (off by default, it overrides a safety stop), resumes the mowing once the robot is level
and still for 10 s, at most 3 times per mowing and never twice at the same spot; the STOP button (app or robot) cancels
it, and a refused or failed resume raises an alert. Tests: `LiftResumeTest`.

Version 1.22.0 (197): **Pause button on the mowing bar**. The only way to stop a mowing from the map was STOP, the full
safety stop, which also closes the robot link (and the gateway connection). The mowing bar now has a **Pause** button
next to STOP: the robot and blades stop as with any stop, without an alarm, but the link stays up and the progress is
kept, so the resume panel ("Paused") continues the mowing where it stopped. A pending automatic resume after a lift is
canceled. Test: `InterruptionSummaryTest`.

Version 1.23.0 (198): **A lifted place is skipped like a blockage**. With "Resume after a brief lift" on, the mowing
resumed at the place where the lift sensor had tripped, and the robot, pivoting on the same uneven ground, was lifted
again there. The automatic resume now skips the place as the app already does for a blockage: the segment around the
lift is deferred to the end of the mowing and the rest goes on; lifted again while retrying that segment, the short
piece is given up (counted as skipped) and the mowing still goes on. Lifted again at the same place before getting
away from it, the resume is left to the user. Up to 5 automatic resumes per mowing (3 before). Tests:
`RobotBleLiftResumeTest`, `LiftResumeTest`.

Version 1.23.1 (199): **Headlamp button always enabled on models with a headlamp**. The map's headlamp button was greyed
out until the robot link was ready, and on the account map. For a model with a headlamp (the Yuka family, Yuka mini 600
tested, or any robot that has already answered a headlamp read) it is now always enabled, except on the demo map; a tap
without the robot link says "Headlamp: robot not connected". Other models keep the button enabled only with the link up.
Test: `HeadlampTest`.

Version 1.23.2 (200): **Resume refused by a new obstacle says so**. A clothes line pole saved as an obstacle after a
mowing was interrupted made every resume fail with "Route outside the safe surface": the resume replays the stripes
planned at the start, and some now cross the pole. The refusal now names the obstacle added or changed since the mowing
started and says to start a new mowing (its plan goes around it) or remove the obstacle to resume. Test:
`RobotBleResumeObstacleTest`.

Version 1.23.3 (201): **A small point obstacle no longer makes the route "not validated"**. The robot keeps radius +
margin + turning clearance from an obstacle, but the coverage target only removed the obstacle itself: the ring the
blades can never reach counted as unmowed. A 5 cm clothes line pole took Area G (21 m²) from 98.8 % to 93.8 %, under
the 95 % threshold. That ring is now left out of the target, like the inset of the no-go zones (Area G with the pole:
96.4 %, validated). Test: `PointObstacleCoverageTest`.

Version 1.23.4 (202): **Passes come up to a thin obstacle's avoided area**. The pass generator applied the zone's 0.6 m
boundary margin to a local obstacle smaller than it: a 5 cm clothes line pole without margin kept the passes 67 cm away
instead of its avoided area (radius + turning clearance, 48 cm), leaving 0.5 m² unmowed around it, and Area G stayed
"not validated" (93.8 %) even after the pole's margin was set to 0. The reserve is now the obstacle's avoided area plus
2 cm; larger obstacles keep the same reserve as before. Area G with the pole: 97.5 %, validated. Test:
`PointObstacleCoverageTest.passesComeUpToTheAvoidedAreaOfAThinPole`.

Version 1.23.5 (203): **On-screen STOP keeps the link**. STOP on the pilot was the full stop that also closed the link to
the robot (and the gateway connection), so the app looked unresponsive afterwards. The STOP buttons on screen (bottom bar,
map) now call `RobotBle.halt()`: the same safety stop (route, tests, campaign and automatic resume cancelled, zero speed,
blades off, progress kept for the resume panel) with the link kept. Without a ready link, the full stop as before. The
notification STOP and removing the app from the task list still stop and disconnect. Test: `RobotBleHaltTest`.

Version 1.24.0 (204): **Gateway stays reachable and keeps its own Wi-Fi log**. On 2026-11-29 the gateway phone, screen
off and no pilot connected, did not answer on its address nor announce itself for 7 minutes, until its screen was turned
on, and nothing on it said why.
- `GatewayLog`: the gateway's own journal, `gateway-log.jsonl` (capped at 2 MB plus one previous part), with its start,
  stop and every message of the gateway screen.
- `GatewayWifiWatch`: every 10 s, Wi-Fi, address, signal, channel, screen, Doze, listener, pilot and a probe of the
  router. Logged on the first sample, on every change, when the router stops answering (2 probes) and again with the
  outage length, and every minute. The router probe doubles as a heartbeat keeping the Wi-Fi active with the screen off.
- Wi-Fi lock held as long as the gateway runs (it was released when the pilot left), plus a multicast lock
  (`CHANGE_WIFI_MULTICAST_STATE`) so the mDNS announcement is still answered with the screen off.
Tests: `GatewayWifiWatchTest`; `GatewayServiceTest` now expects the Wi-Fi lock kept after the pilot leaves.

Version 1.25.0 (205): **Outage notifications can be turned off and clear themselves on reconnection**. Every
reconnection posted one more "Link restored" notification on top of the loss one, which was tiresome.
- Notifications → ⚙ → Outages: "Notify prolonged outages" (on by default) covers Prolonged BLE loss, Robot offline,
  Gateway disconnected and Prolonged RTK loss. Off: neither notified nor listed in the panel; an `alert_muted` event is
  still written to the log. `OutageAlertSettings`.
- Telemetry back: the Bluetooth, offline and gateway notifications are removed (`LocalNotifications.resolve`), and the
  robot's group summary with them when nothing else is shown; no "Link restored" notification any more. FIX back: the
  RTK loss notification is removed. The panel keeps the entries, and an outage returning within the 15 min cooldown is
  posted silently.
Tests: `LocalNotificationsTest`.

Version 1.25.1 (206): **Service keeps its scroll position on back**. Opening an entry of the Service summary then going
back scrolled the summary to the top every time. `RobotPanel` now keeps the saved state (scroll, fields) of the
summary and of parent pages (Manual control, Obstacles) in a `SaveableStateHolder` while a page opened from them is
shown; a page left by back or otherwise starts from the top the next time it is opened.

Version 1.25.2 (207): **Gateway reachable again on Android 17**. On 2026-11-30 the pilot's "Find and test" failed with
"192.168.1.50 unreachable (timed out) and gateway not found on the Wi-Fi" while the gateway answered from a PC on the
same Wi-Fi (challenge received in 0.6 s). Since the app targets API 37, Android 17 blocks connections to the local
network and its mDNS search without `ACCESS_LOCAL_NETWORK`, and a blocked TCP connection fails as a timeout.
- `ACCESS_LOCAL_NETWORK` declared, and asked with the Bluetooth permissions on Android 17+ (`localNetworkPermissions`):
  automatic search, Service search, setup assistant, becoming the gateway. Refusing it does not block direct Bluetooth.
- "Find and test" asks for it first; refused, it says to allow "Nearby devices" instead of timing out.

Version 1.25.3 (208): **Mowing resumes by itself after the gateway's Bluetooth queue saturates**. On 2026-11-30 the
gateway phone, on weak Bluetooth, stopped its autonomous tracking three times in one morning with "BLE interrupted:
write queue saturated (5–6 frames pending)", and each time the mowing ended with its progress kept for a manual resume.
- `LinkStall`: a congested link (write queue saturated, write unconfirmed for a moment) with the robot stop confirmed by
  the gateway is now resumed like a tracking lost by the gateway: 5 s pause for the queue to drain, then resume from the
  robot's real position (`route_link_stall_recovery`), up to 8 times per mission. A closed link, a write refused by the
  robot or an unconfirmed stop still end the mission.
Tests: `LinkStallTest`.

Version 1.25.5 (210): **Yuka mini: cutting starts without waiting for a height report**. Its cutting height is a knob on
the robot, but every tracking starting with the blades waited for the robot to report the requested height: 4 to 67 s on
2026-11-30, and 146 s without a report at 19:47 (stopped by "Range too long: 1 m not covered in 146 s").
- `ModelSupport.fixedCutHeight`: `Yuka-MN` names. `LegSpec.fixedHeight` (flag 64, ignored by an older gateway) set by
  the pilot; the gateway's `LegRunner`, the pilot's own tracking and the cutting test skip the height wait for it.
- 1.25.4 (209, zero-speed commands while waiting for the height, against -2804 "robot control is delayed due to poor
  Bluetooth connection" at the start of a cutting tracking) is withdrawn: -2804 came back with it (19:46:31, 19:50:03)
  and it delayed the simulated robot's commands. The cause of -2804 is not known yet.
Tests: `LegRunnerTest.fixedHeightStartsCuttingWithoutAHeightReport`.

Version 1.25.6 (211): **Gateway log: what the robot received at the start of each tracking**. -2804 "robot control is
delayed due to poor Bluetooth connection" came back on 1.25.5 at 20:13:58, 2.4 s into a blades-OFF link after a back-off,
the robot turning in place, link at -26 dBm: blades and height are not the cause, and neither phone recorded the writes.
- `StartTrace`: the gateway's writes during the first 6 s of a tracking (label, motion setpoint, write time, queue) and
  the robot states seen, written to the gateway log as `gateway_start_trace` when the window ends, on an immediate stop
  (-2804 included) or at the next tracking. Not sent to the pilot.

Version 1.25.7 (212): **Mowing resumes straight away after a brief lift**. The automatic resume waited for 10 s without a
lift and then 10 s level and still, about 20 s in all; on 2026-11-30 at 20:21:54 it was taken for no resume and the
mowing restarted by hand 11 s after the lift.
- `LiftResume.SETTLE_MS` 0 (was 10 s), robot state polled every 250 ms (`POLL_MS`, was 1 s): resumed as soon as the robot
  is level, two positions agree within 5 cm and the stop of the lift is fully written (blades OFF, back-off, queue),
  otherwise the start would be refused and the resume given up.
- Pause no longer opens the mowing report over the map: the interrupted mowing is still saved in the history, and the
  report opens as before when the mowing finishes or stops for another reason.

Version 1.25.8 (213): **A Wi-Fi cut while a route is sent to the gateway no longer leaves the robot standing**. On
2026-11-30 at 20:33:56 the automatic resume after a lift worked (1.2 s), then the gateway link was cut 1 s later in the
middle of the route upload: the receipt was lost with the old connection and the pilot waited for it up to 60 s, robot
idle, until a manual pause and resume 25 s later.
- `RemoteLegs.linkResumed`: on the gateway reconnection, an upload still waiting for its receipt fails at once
  (`UploadCut`) and the route is sent again on the new connection (`gateway_upload_resend`, up to 3 times).
Tests: `RemoteLegsUploadTest.anUploadCutByTheWifiFailsAtTheReconnectionAndIsSentAgain`.

Version 1.25.9 (214): **The headlamp button works while the gateway mows**. On 2026-11-30 at 22:11 four headlamp
presses during a route did nothing: during gateway tracking the pilot writes nothing to the robot (a pilot write takes
control back and stops the route), so the command was silently dropped; it only passed once the mowing was paused.
- Headlamp on/off and its state read are now handed to the gateway (frame `LEG_ACCESSORY` 0x89), which writes them
  between its own setpoints without stopping the route; anything other than a headlamp command is refused
  (`GatewayAccessory`). The gateway announces it with the `accessory` capability; with an older gateway the pilot says
  to update it instead of dropping the press silently.
- Both phones must be on 1.25.9.
Tests: `GatewayAccessoryTest`, `GatewayDiscoveryTextTest`.

Version 1.25.10 (215): **The robot no longer heads home at 25–30 % with a 15 % return threshold**. The return reserve
("Never Die Outside") priced the drive back with the mowing duration factor (about 4 with 10 cm rows: pivots, row ends,
lifts, pauses), so a short return looked several times longer than it is: on 2026-11-29 the robot went back at 27 to
30 %, and on 2026-11-30 a 23 m return driven in 60 s plus 93 s of docking (under 1 point of battery) was decided at
18 %. The return is now priced as a drive (`ReturnReserve.RETURN_TIME_FACTOR` = 1, the path's shape is in the detour);
the runtime, the 25 % energy margin, the 60 s docking allowance and the reserve are unchanged. The finish-without-recharge
estimate still uses the mowing factor, since it covers mowing.
Tests: `ReturnReserveTest.aShortReturnIsPricedAtADriveNotAtTheMowingPace`.

Version 1.25.11 (216): **The "Outer margin" setting can be changed with no border loop**. The slider was disabled whenever
the outer border passes were set to 0, although the planner still uses the margin then: without a loop, the rows stop at
the margin plus half a cut from the boundary (`CoveragePlanner`, bare inset). It is now always settable.

Version 1.25.12 (217): **A turn refused by the robot (-2804) no longer ends the mowing, and is no longer blamed on
Bluetooth**. The gateway's start traces of 2026-11-30 (23:17:08, 23:17:48, 23:18:33, 23:32:17) show -2804 ("robot control
is delayed due to poor Bluetooth connection") dated by the robot at the very instant of a full-speed spin on the spot,
every write confirmed in 35 to 64 ms, always at the same place (x -3.11, y -3.42) right after a stop for an obstacle; the
heading moved 5° at most. 23 other full-speed spins from standstill, elsewhere, went through. The robot refuses to turn
when it is pressed against something.
- Every range starts its rotation progressively: 150 at the first command, full rate after 0.8 s (`TurnStart`), on the
  gateway and on the pilot.
- After a refusal the pilot backs off 20 cm and restarts with a gentle turn (capped at 200 for 4 s, LegSpec flag 128;
  an older gateway ignores it).
- A second refusal at the same place (within 50 cm, remembered 30 min across resumes) stops the mowing with a message
  saying the robot looks stuck there; a mowing resumed by hand from such a place restarts gently.
Tests: `TurnStartTest`, `LegRunnerTest.aSpinFromStandstillStartsProgressivelyAndGentlyAfterARefusal`.

Version 1.25.13 (218): **The back-off after a refused turn now actually runs during gateway mowing**. On 2026-11-30 at
23:47 the robot stopped facing the clothes line pole (centre 0.50 m from it, heading 171°, pole at 166°), started its
turn gently (150, 232, 312) and still got -2804: spinning there sweeps the chassis corners into the pole. The pilot's
general robot-error handling (`RobotAlertCenter`) stopped the mowing on the -2804 itself, before the gateway's result
reached the back-off and gentle restart of 1.25.12. During gateway tracking a -2804 is now left to that result (the
gateway has already stopped the robot); elsewhere it still stops as before.

Version 1.25.14 (219): **A spin on the spot that does not turn no longer leaves the robot standing silently**. On
2026-11-30 at 23:59:30 (pilot clock) the back-off and gentle restart of 1.25.13 ran, then the gentle spin (200) was sent
for more than 40 s with the heading fixed at 168.4°, robot 1 m from the clothes line pole, no error from the robot and no
notification: a pure pivot never counted as "no progress". A spin that turns less than 10° in 6 s now stops the tracking
("Turn blocked", `PivotStall`), on the gateway and on the pilot, and is handled like a refused turn: back-off and gentle
restart once, then the "robot looks stuck" stop at the same place.
Tests: `TurnStartTest.aSpinThatDoesNotTurnIsReportedAsABlockedTurn`.

Version 1.25.15 (220): **Rows no longer end facing an obstacle up close, and the back-off after a refused turn is
settable**. With nothing on the lawn, every refused turn of 2026-11-30 came within 1.06 m of the clothes line pole and
within 25° of facing it, while the robot could always reverse: most likely the firmware refusing to turn towards an
obstacle its camera sees close ahead, not the robot pressed against something. Three changes:
- Planner: a "Turn clearance in front of obstacles" setting (mowing task, default 1.2 m, 0 = off) cuts two 30° cones along
  the rows in front of and behind each mapped obstacle, so a row never ends facing it closer than that (`FacingKeepOut`).
  Rows passing beside it are kept; the grass in the cones is left unmowed.
- Recovery: "Back-off after a refused turn" (default 1.0 m, 0.2–2 m, was a fixed 20 cm), shortened to what the map allows
  behind the robot.
- Messages: the recovery status and the stop now name the mapped obstacle ahead and its distance, say the robot most likely
  refuses to turn towards it, and point to the two settings; with no mapped obstacle ahead they say something unmapped
  may be in front of it.
Tests: `FacingKeepOutTest`, `TurnStartTest.aSecondRefusalAtTheSamePlaceSaysTheRobotLooksStuck`.

Version 1.25.16 (221): **The joystick works at low battery**. It refused any movement at 30 % or less ("Battery unknown
or ≤30 %"), so on 2026-12-01 at 01:00, with the robot stopped next to the clothes line pole at 30 %, it could not even be
driven back to the dock by hand. The joystick (blades OFF) is now refused only at 5 % or less, or with an unknown level.
Tests: `RobotBleManuelTest`.
Also in 1.25.16: **leaving an obstacle's reserve no longer stops the mowing just after the escape**. On 2026-12-01 at
00:55, after raising the clothes line pole's margin to 0.4 m, the robot started 0.47 m from it, escaped straight ahead to
0.74 m and was stopped on the next edge while moving away ("Local obstacle inside the robot envelope", tracking reserve
0.78 m); the recovery then backed it 10 cm towards the pole, the robot refused (-2804) and the mowing stopped. The escape
rules now stay on until the robot is out of the tracking reserve (it is still stopped if it moves back towards the
obstacle), on the gateway and the pilot, and the recovery never backs off towards a mapped obstacle within 1.5 m (the
escape ahead is used instead). Tests: `EscapeNearPoleTest`.

Version 1.25.17 (222): **The turn clearance in front of obstacles no longer blocks the route**. The grass it leaves unmowed on
purpose (0.66 m² in front of the clothes line pole in the Area G zone on 2026-12-01) counted as a residue: 94.6 %
coverage, "Route not validated", Start disabled. It is now left out of the coverage target, like the ring around
obstacles. Tests: `PointObstacleCoverageTest.turnClearanceInFrontOfAPoleStillValidates`.

Version 1.25.18 (223): **Readable turn settings**. "Turn clearance in front of obstacles" was shown as a column two
characters wide: its value ("rows end 1.2 m before an obstacle ahead") took the whole row. The two turn settings now show
just the distance ("1.2 m", "off").

Version 1.25.19 (224): **No deck height on the Yuka mini**. Its cutting height is set by hand with a knob, so the app no
longer shows any height for it: no cutting height, cutting passes or first pass height in the task settings (a single
pass is planned), no height in the route summary, the running mowing, the live bar, the account status or the debug and
blade test pages, and no "Cutting height" page in Service. The LUBA 2 keeps them all.

Version 1.25.20 (225): **The pilot no longer connects to the robot over direct Bluetooth by itself**. With a gateway set up,
a search that did not reach it fell back to direct Bluetooth: on 2026-12-01 at 02:15, with the gateway app closed by an
update, the pilot took the robot's Bluetooth link from too far, it kept dropping and the mowing could not start (this is
also the "app keeps connecting directly to the mower" seen earlier). An unreachable gateway is now retried, with a hint to
check the app is open on the gateway phone; direct Bluetooth only happens from Service → Connection, "Connect over
direct Bluetooth". Tests: `RobotBleDiversTest`.

Version 1.25.21 (226): **Simulation dialog: real buttons to finish it or mow the route**. "Finish and prepare another
scenario" was bold text that did not look like an action, so a finished simulation seemed impossible to leave. It is now a
button, and once a simulation has run, "Mow this route" hands the same route to the robot (when connected), as the Run
this route panel already did.

Version 1.25.22 (227): **Wider tracking limits for the Yuka mini**. Its driven rear wheels and front casters do not hold
a line as tightly as the LUBA 2 AWD: on 2026-12-01 at 02:34 it left the dock 9° off the axis and was stopped at 11 cm from
the 10 cm exit corridor. For the Yuka mini (`ModelSupport.casterFront`) the dock exit corridor is now 15 cm and the route
deviation 45 cm (`TrackingTolerance`, set on connection on the pilot and on the gateway, which runs the tracking). The
chassis envelope, obstacle reserves and base safety zone are unchanged; the LUBA 2 keeps 10 cm and 30 cm. Tests:
`TrackingToleranceTest`.

Version 1.25.23 (228): **Task settings remembered per area**. Selecting zones brings back the settings last used on
them (mode, spacing, direction, borders, U-turns, speed, height, passes), instead of those of the last task on any area;
a set of zones never mowed starts from the last task. One entry per set of zones mowed together, order ignored
("mowing_task_areas" preferences). The recharge thresholds and return reserve concern the battery and stay shared.
Tests: `MowingTaskAreaTest`.

Version 1.25.24 (229): **Leaving the dock: the first metre is not held to the corridor**. On 2026-12-01 at 12:23 the
dock, not yet fixed to the pavers, swung the Yuka mini 20 cm sideways over its first 28 cm while it still faced the
exit axis, and the exit stopped ("Deviation from the exit corridor >15 cm (20 cm)"). Over the first metre along the axis
(`DockExit.GRACE_M`) only a deviation beyond 50 cm stops the exit and the travelled direction is not checked; past it, the
usual corridor (10 cm, 15 cm for the Yuka mini) and the direction, measured from there. The chassis envelope (obstacles,
no-go zones, map edge) is checked all the way. Tests: `DockExitLegTest`.

Version 1.25.25 (230): **Leaving the dock: past the first metre, the corridor follows the line actually taken**. On
2026-12-01 at 12:34 the Yuka mini published 173.5° on the dock and drove off in a straight line at 182° (same at 02:33):
16 cm off the docked axis after 1 m, stopped. The direction travelled over the first metre must still be within 15° of the
axis; the 15 cm corridor (10 cm LUBA 2) and the direction check then apply around that line. Tests: `DockExitLegTest`.

Version 1.25.26 (231): **Robot locked: the mowing resumes by itself once it is unlocked on its buttons**, like the
Mammotion app. On 2026-12-01 the Yuka mini locked itself; it was unlocked a few minutes later and the app did not resume.
The automatic resume after a lift now waits up to 30 minutes for the robot to be level, still and unlocked (was 2
minutes), and a mowing stopped for another reason (12:36, "Blade rotation interrupted") that the robot then locks within
15 s is resumed the same way, unless the user had pressed STOP or pause (app or robot). The lift notification is removed
once the mowing is going again. Needs "Resume after a brief lift" on (smart features). Tests: `RobotBleLiftResumeTest`.

Version 1.25.27 (232): **The Yuka mini looks like a Yuka mini**. A connected `Yuka-MN…` robot is now its own model
(`RobotModel.YUKA_MINI`, "Yuka mini") with a project illustration on the home screen and the Robot page
(`robot_illustration_yuka_mini`, original drawing, not a Mammotion photo), and the maps draw it from above with two large
rear drive wheels and small front casters (`drawYukaMini`, chosen by `RobotLook` on connection) instead of the
four-wheel LUBA 2. Drawn in the LUBA 2 footprint the planner uses. Other Yuka models keep the generic entry.

Version 1.25.28 (233): **No mowing report nor notification for a brief lift, only when the robot locks itself**. With
"Resume after a brief lift" on, a lift reported by the robot during a mowing now stops it quietly: the mowing report and
the Lift / Unexpected stop notifications are held back while the automatic resume waits. They come once the robot is
still reporting itself lifted 5 s later (locked, waiting for its buttons: `LiftResume.LOCKED_MS`), when the automatic
resume is refused or fails, or when the wait is cancelled; a mowing that resumes drops them (the interruption stays in
the history). Tests: `RobotBleLiftResumeTest`.

Version 1.25.29 (234): **Yuka mini: its own 19 cm cutting width and a 12 cm pass spacing**. The planner assumed the
LUBA 2's 40 cm deck for every robot, so the route preview's coverage and unmowed area for a Yuka mini (19 cm, single disc)
were overstated: 25 cm passes would have shown full coverage while leaving a 6 cm strip between passes. The cutting width
now follows the connected robot (`Geometry.CUT_WIDTH_M`, set on connection from `ModelSupport.cutWidthM`): coverage,
simulation stripes and border loop insets use 19 cm for a Yuka mini. Its spacing defaults to 12 cm, the LUBA's
proportion (25 cm on 40 cm); a spacing above 13 cm on a Yuka mini (a LUBA default) is brought back to 12 cm when the
robot connects or an area is selected, a narrower one is kept. The LUBA 2 is unchanged. Tests: `RobotCutWidthTest`.

Version 1.25.30 (235): **Lawn friendly U-turns used again with the Yuka mini; refused lift resumes no longer show a
mowing report**. With the 19 cm cut of 1.25.29, the grass a rolling U-turn leaves at the pass ends made the one-in-six
pass order cost 1.27 times the zigzag in an open zone (Area E), and the planner, which kept it only when cheaper,
pivoted everywhere although "Lawn friendly" was chosen. The rolling order of a cell is now kept up to 1.5 times the
zigzag (`CoveragePlanner.LAWN_COST_TOLERANCE`); narrow zones with ragged edges (Area D: 2.2 times, the route split
into 16 pieces instead of 2) still pivot. The route preview shows "Rolling U-turns: n of m sections", or why none
fit. Lifts: a lift within 1.5 m of a spot resumed earlier was refused as "lifted again at the same place" for the rest
of the mowing, so the next pass beside it (13:32, six minutes later) was left to the user three times; a spot now stops
counting once 3 m have been mowed since its resume (`LiftResume.AWAY_M`). A refused resume (robot not locked, resumable
from the app) gives its one notification and no mowing report nor lift alerts. Manual control: a refused or interrupted joystick
(robot not ready, robot error, guard tripped) now pops up a "Manual control stopped" dialog until acknowledged
(`RobotUi.manualError`, `ManualErrorDialog`, on the manual page and the record-by-driving page); the note under the
joysticks was out of sight unless the page was scrolled. A release or a finger held after a stop is not a fault and
pops nothing. Tests: `LawnTurnToleranceTest`, `LiftResumeTest`, `RobotBleLiftResumeTest`, `RobotBleManuelTest`.

Version 1.25.31 (236): **Lawn friendly U-turns in narrow zones with ragged borders**. Area D still pivoted: its pass
ends are staggered 0.8 to 4.5 m along a slanted border, and every rolling U was refused because it could not sweep the
pass part it shortened. Lawn friendly now allows the oblique U-turns of the Zamboni mode (`TurnOptimizer.OBLIQUE_UNSWEPT_M`,
at most 30 cm left in the acute corner), and keeps the rolling order up to twice the zigzag cost (was 1.5): Area D gets
rolling U-turns in its 3 eligible sections, at the price of 29 pieces instead of 15 (transits without cutting) and about
10 m more on 695 m. The "Rolling U-turns" line of the route preview also shows in the Optimised mode, which uses the same
order. Tests: `LawnTurnToleranceTest`.

Version 1.25.32 (237): **Maximum cost of rolling U-turns as a setting**. The limit of 1.25.31 (rolling order kept up to
twice the zigzag cost) is now the slider "Rolling U-turns: maximum cost" (`LawnTurnCostSetting`, × 1.0 to × 3.0 in
steps of 0.1, default × 2.0, kept in the "planner" preferences), shown under "Lawn friendly" when it is on. Higher:
rolling U-turns in more places, with more transits between pieces; × 1.0: only where they are no dearer than pivots.
The route is computed again when it changes. Passed to the planner through `PlanningConfig.lawnCostTolerance`. Tests:
`LawnTurnToleranceTest`.

Version 1.25.33 (238): **Recharge through the Mammotion return, without the supervision tick**. "Recharge" used to drive
the local DumbyLuba route to the front of the base (supervision ticked on the pilot) and only then hand the docking to
the official Mammotion return. It now sends the official return straight away from wherever the robot is, as the
Mammotion app does (`RouteOrchestrator.baseAction`, `RecoveryActions.nativeReturnToBase`); refused here, or not started
by the robot within 15 s, the local route takes over as before (event `native_return_fallback`). The "I am supervising
the robot…" tick is gone from both Recharge buttons (station dialog, and the account return when Bluetooth is not
connected); "Leave the station" keeps it. The out-of-hours return goes the same way. Tests: `RobotBleTonteTest`,
`RobotBleSecuriteTest`.

Version 1.25.34 (239): **Mow while driving on the manual control page**. A "Mow while driving (blades on)" tick under "I
am supervising the robot": while the joysticks drive, the manual mowing command (`mow_ctrl_by_hand`, already renewed
every 500 ms for the bumper) also turns the discs on, with the blade test's sequence: manual mowing mode first, discs
only once state 20 is observed (`ManualDrive`). On release or any stop the blades go through the verified OFF
(`BladeController.stopManualBlades`: OFF, zero speed, fresh OFF state awaited, STOP if not confirmed within 5 s); a STOP
from elsewhere writes the blade OFF as for any blade activity. Refused above 30 % battery only (blade test floor) and for
validated models; the tick resets when leaving the page, so recording by driving never mows. The safety notice changes
while it is ticked. Tests: `RobotBleManuelTest`.

Version 1.25.35 (240): the "Rolling U-turns: maximum cost" slider goes up to × 10 (was × 3), in steps of 0.1, the choice
left to the user (`LawnTurnCostSetting`); default still × 2.0.

Version 1.26.0 (241): **Gateway logs its Wi-Fi access point and each roam.** With several access points on one SSID
(e.g. OpenWrt APs steered by usteer-ng), the gateway's Wi-Fi log now carries the BSSID it is associated with, and a roam
is written as "roamed A → B (-74 → -55 dBm, 2437 → 2462 MHz)" so it can be matched against the AP logs. Android only
shows the BSSID with precise location allowed all the time and location on: a new "Access point logging" group on the
gateway screen shows the state and asks for it (the gateway never reads its position). Without it nothing changes; a
channel change is still logged as before. Tests: `GatewayWifiWatchTest`.

Version 1.26.1 (242): **Low-battery return threshold follows the robot; docking hand-off tolerates a pivot slide.**
The return reserve threshold handed to the gateway was computed once at the start of each leg: on 2026-12-01 the robot
left the Area D at 19 % with a 15 % low threshold, because the last leg started 30 m from the base (19 %) and the
battery reached it 21 m out, where the same model gives 17 %. The pilot now sends the return cost model with the leg
(`ReturnCost`, optional trailing field of `LegSpec`) and the gateway re-evaluates the threshold from the robot's
position; an older gateway keeps the frozen value. Docking: the final pivot to the docking heading slid the robot 20.0 cm
off the approach point and the hand-off to the Mammotion return (20 cm limit) was refused with "Point in front of the
base not reached"; the official return then docked from that very spot. The limit is now 40 cm, pilot and gateway
(`OrphanDock.APPROACH_M`). Tests: `ReturnReserveTest`, `LegRunnerTest`, `OrphanDockTest`.

Version 1.27.0 (243): **New mowing limited to part of the route: start at x %, stop at y %.** Mowing settings → "Part
of the route": a range in % of the cutting distance of the prepared route (`MowRange`). The robot links blades OFF to
the x % point, mows up to the y % point, then returns to the base. The part is a single portion of the plan (the smart
resume `MissionSpan`), so an interrupted partial mowing resumes within it and still stops at y %; the parts left out
are counted as skipped. Not saved in the task settings (back to the whole route when the app restarts), and a partial
mowing is left out of the estimates by default ("Use for estimates" in its history). For example: plan a new mowing on
the moved base and leave out the 23 % the interrupted one had mowed. Tests: `MowRangeTest`.

Version 1.27.1 (244): **Dock exit learns the line the robot really takes.** On 2026-12-01 the Yuka mini, on a loose dock,
published 173.5° while charging but backed out at 182°, 190° then 195°, and the exit was stopped twice with "Station exit
deviated". Each exit from the dock (completed or stopped after at least 60 cm) now records the direction actually
travelled; the base axis (link point, safety zone, exit check) becomes the mean of the last 3 exits on that dock, rounded
to the degree, while the robot at rest is still checked against the heading it publishes there (sent to the gateway with
the exit leg). A dock moved more than 40 cm or turned more than 5° starts afresh. The travelled line may also be up to 25°
(was 15°) off the axis, for a dock still shifting between dockings. Logged as `route_dock_exit_learned`. Tests:
`DockExitMemoryTest`, `DockExitLegTest`.

Version 1.28.0 (245): **Sweep pattern: as few pivots as possible.** The Yuka mini tears the lawn when it pivots. A new
"Sweep pattern" option under "Lawn friendly" keeps every Lawn friendly turn and adds: the passes of each section in
racetrack order (every U-turn 0.7–2.4 m wide, so it rolls; no narrow step between groups of passes), the outer loops
driven as one spiral (each lap eases inwards onto the next over 1.5 m instead of pivot, sideways step, pivot), and the
orientation chosen by pivot count. The route summary shows the pivots of the mowing and its runs. Area D (12 cm,
9 outer loops), whole simulated route: 5 pivots instead of 55 with Lawn friendly, none while mowing, 1049 m instead of
958 m; the orientation went from 60° to 30° by itself. Outer loops are recommended: they are the band the turns use.
Tests: `SweepPatternTest`.

Version 1.28.1 (246): **Sweep is a route mode.** The sweep pattern of 1.28.0 was a toggle hidden under Advanced settings →
Lawn friendly. It is now a "Sweep" tile in Route mode, next to Zamboni and Spiral: rolling turns always on, at least 8
perimeter loops set when it is chosen (still adjustable), direction chosen by pivot count, "Pivots in place" in the
route summary. Perimeter loops now go up to 10 (were 4). A task saved with the 1.28.0 toggle plans as Lawn friendly.
Tests: `MowingTaskSettingsTest`, `SweepPatternTest`.

Version 1.28.2 (247): **RTK layer of the signal map no longer red in FIX.** The layer read FIX as `pos_level = 0`, which
the Yuka mini never sends (`pos_level` 1 with `rtk.status` 4 FIX in 3988 reports on 2026-12-01, 2 with 5 Float in 134),
so every cell was red while the status bar showed Fix: the same mistake the alerts had before 0.55.1. Samples now
record `rtk.status` (saved, and sent by the gateway at the end of its sample frames: an older pilot ignores it) and the
layer shows FIX green, Float amber, anything else red; samples recorded before fall back on the level seen with each
status (0 or 1 FIX, 2 Float), so the existing map is corrected without a new survey. Tests: `SignalSurveyTest`.

Version 1.28.3 (248): **Blades up to speed before moving; transits drawn apart.** The robot drove off as soon as the
blades were commanded (rotation only checked within 5 s), so the Yuka mini started each cutting stretch with its blades
still spinning up. Each cutting range now holds the robot still until the rotation is confirmed, then 2 s more
(`BladeSpinUp`), on the gateway and on the pilot; "Blades spinning up" is shown meanwhile. On the map, the trail actually
driven is now blue where the robot reported its blades stopped (transits, dock exit and return) and stays green where
it mowed; the planned route is still the white line. Tests: `LegRunnerTest`.

Version 1.28.4 (249): **Blade wait fixed.** The 1.28.3 wait for the blades to spin up stopped renewing the blade
command (every 0.6 s while moving): the Yuka mini pipped, dropped the start and the route stopped with "Blade rotation
not confirmed" (2026-12-01 19:52 and 19:53). The command and the error query are now renewed during the wait, on the
gateway and on the pilot. Tests: `LegRunnerTest`.


Version 1.29.0 (250): **Follow the mower while mowing.** New map setting (Map sheet, "On the map"): when a mowing
starts, or the map is opened during one, the view zooms to about 12 m around the mower and "Follow the robot" turns on,
instead of the whole map. A one-finger drag stops the following as before. Off by default. Tests: `MapDisplayTest`.

Version 1.29.1 (251): **Out of the zone after a pivot: straight back-off on the map.** 2026-12-01 at 20:17 (Yuka
mini): 24 cm off the line at the end of a pass by the border, the robot pivoted the wrong way towards the step to the
next pass and stopped with its chassis out ("Robot envelope outside the safe corridor"). Its trail was then no longer
behind it: the back-off along the trail stopped after 20 cm with the chassis still out and the mowing stopped ("No safe
link to rejoin the route") until it was backed off with the joystick. When no back-off along the trail brings the
chassis back inside, a straight back-off (heading unchanged) is now tried, kept if the chassis is back inside within
50 cm and checked on the map (borders, no-go zones, known obstacles) up to 1 m (`DriftRecovery.mapStarts`). Tests:
`DriftRecoveryTest`.

Version 1.29.2 (252): **Preview of a part of the route.** With "Part of the route" set (start at x %, stop at y %), the
preview still showed the whole route. The cutting left out before the start and after the stop is now greyed (dashed
centre line), with "Start x %" and "Stop y %" markers where the mowing starts and stops (`RangePreview`, measured along
the preview's paths in their order, the same as the mowing). Tests: `RangePreviewTest`.

Version 1.30.0 (253): **Sweep: pivots in place only as the last resort.** In Sweep mode the Yuka mini now turns before or
after a corner rather than on the spot, even when the route gets a little longer. The links between runs are rolling
curves (`RollingLink`: Dubins paths from the end of one run, on its heading, to the start of the next, on its heading, at
a radius of 0.8 to 0.35 m, checked against the chassis envelope). The usual link with pivots is kept only when no curve
fits. Racetrack chains now start from where the previous one stopped, so passes too close for a rolling U still alternate
direction: before, neighbouring passes all ran the same way and were joined by a diagonal back with two 178° pivots.
U-turns may also give up up to 1.5 m of pass end where the outer loops have already mowed it. Area D, 8 loops: 52
pivots down to 14. Needs a re-plan. Tests: `RollingLinkTest`, `SweepPatternTest.brokenChainsStillAlternateSoNeighboursJoinWithAU`.

Version 1.30.1 (254): **Docking retried after "Recharge has failed".** On 2026-12-01 at 21:16 the robot's own docking,
asked from the approach point in front of the base, wiggled on the spot for 9 s and gave up with -1203 "Recharge has
failed", and the mowing was interrupted. The same request from the same spot docked at once (21:25). The app now asks
again, up to 3 attempts 3 s apart, while the robot is within 1 m of the approach point (`NativeDocking.retry`); a 5 min
timeout is not retried. A -1203 no longer stops the route while it is docking (the docking watch decides), nor when it is
dated before the route started: the robot reported the 21:17:02 error only at 21:22:37 and it stopped the resumed
mowing (`NativeDocking.ignoredRouteError`, event `recharge_error_handled`). Tests: `NativeDockingTest`.

Version 1.31.0 (255): **Delete a zone, no-go zone or passage from the robot.** Map sheet → Sync with the Mammotion app →
"Delete from the robot" lists the elements stored in the robot (tap one to outline it in red on the map). Delete asks
for confirmation, naming the no-go zones and passages inside a zone (the robot may remove them with it), then deletes it
by its hash without moving the robot, reads the robot map again to check it is gone, removes the phone corrections made
on it, and reports anything else the robot removed (`MapSyncRunner.delete`). The sync row is no longer greyed out when
there is no correction. Tests: `MapSyncRunnerTest` (4 new).

Version 1.32.0 (256): **Map panels are full pages, and back returns to them.** The Map, Signals and terrain (or Local
mowing / Simulated route), Device status and Latest tasks panels slid up from the bottom; a page opened from them closed
the panel, so system back from that page skipped straight to the map. They are now full pages with a back arrow and the
title at the top (`FullScreenPage`), and they stay open under what they open (sync, border types, corrections, saved
heatmaps, tilt reference, task detail), so back returns to them one step at a time. When they lead to another screen
(Mammotion account, record by driving, full history, robot connection), the open page is noted and opened again when
the map comes back (`MapReturn`).

Version 1.32.1 (257): **Headlamp forced on at full brightness (test).** With the manual switch alone, the robot reported
its headlamp on (`lamp_ctrl` power_ctrl_on, brightness 100), yet the driving lights stayed dim while the app drove it
(ready state 11) and only lit fully during a Mammotion function such as the return to the base. The headlamp button now
also sends `lamp_ctrl` power_on with `ctrl_lamp_bright` and brightness 100. The read-only policy and the gateway accept
this manual switch with a brightness of 0 to 100 (`Commands.manualHeadlamp`); automatic night mode stays refused.
Tests: `HeadlampTest`.

Version 1.32.2 (258): **Headlamp at full output.** At brightness 100 the lights were only slightly brighter. The headlamp
button now asks for 255, above the 0..100 range the robot reports: the driving lights come on at full output from the
start and stay there, as during a Mammotion return to charge (checked on the Yuka Mini, 2026-12-02). The robot still
reads back `lamp_ctrl` power_ctrl_on, brightness 100, so the read value does not show the actual output. The filters
accept 0 to 255 (`Commands.HEADLAMP_BRIGHTNESS`). Tests: `HeadlampTest`.

Version 1.32.3 (259): **Compiler warnings removed.** The border and finishing debug panels checked the robot position
for null again after `fromBase` had already done it ("Condition is always 'true'"). No behaviour change.

Version 1.32.4 (260): **Record by driving: tap a note to see the map under it.** The notes floating over the map (how
to record the chosen kind, robot position unknown, no RTK FIX, paused, outline closed, refusals) hid part of the map. A
tap now hides a note; it shows again if it goes away and comes back later (RTK lost again, a new refusal).

Version 1.32.5 (261): **Self-check 25 without contact no longer blocks the joystick.** 2026-12-02, 09:59 to 10:16, Area
C where the lawn turns to gravel: the robot raised self-check 25 ("outside the task area") again and again inside
the mapped zone, with no contact code, no robot error and the bumper clear. The app took it for a collision: false
obstacle saved on the map, joystick refused, "Unlock" backing off 30 cm without clearing it; moving the robot by hand
then STOP and Start did not clear it either. The joystick (blades OFF) now ignores 25 wherever the robot stands as long
as the bumper and lift sensors are clear (`OffMapLatch.joystickIgnored`), so it can be driven back onto the lawn; the
map shows "Outside the robot's task area" instead of "Robot stuck against an obstacle". A real contact still stops the
joystick through the bumper bits. Moves to a point and mowing keep their rule. Tests: `OffMapLatchTest`.

Version 1.32.6 (262): **Blade-OFF moves to a point and the sync drive no longer stop on self-check 25 without contact.**
2026-12-02, 10:26 and 10:31: the sync of "DL zone 1", recorded by driving beyond the robot's zones (its map no longer
has Area C), drove from area B along Area E and stopped 0.12 m outside it on 25 ("outside the task area"),
before reaching the planned section beyond the map where 25 was allowed; the next attempts were then refused as a
"collision lock". The robot raises 25 as soon as it leaves its zones, which a zone beyond them cannot avoid. Moves to a
point with blades OFF (sync approach and outline trace included) now ignore 25 wherever the robot stands while the
bumper and lift are clear, on the pilot (`ManualDrive.offMapLatchIgnored`) and on the gateway (`LegSpec.latchFree`,
optional trailing field). A real contact still stops them through the bumper bits and the contact code; mowing keeps
its rule. Tests: `LegRunnerTest`, `OffMapLatchTest`.

Version 1.32.7 (263): **Rolling turns are checked along their steering.** 2026-12-02 10:41:17, outline trace of "DL zone 1"
(sync with the Mammotion app): at the sharp south corner the robot was turning while moving, heading 187.8° with its
target at 147° (the follower allows up to 40° off on a curve). The look-ahead projected its envelope 0.3 m straight on
along 187.8°, across the zone edge, and stopped it ("Robot envelope outside the safe corridor": outline left, recording
abandoned), although towards its target it stayed 0.42 m inside. A forward move that is also turning, within 45° of
its target, is now projected towards the target, and its current footprint must still be safe
(`MapNavGuard.motionFailure`, `ROLLING_STEER_MAX_DEGREES`). Going straight on is checked as before. Tests:
`RollingTurnGuardTest`.

Version 1.32.8 (264): **Sync map framed on the robot while it drives.** On the sync page the map showed the whole robot
map, the robot a dot on it. While the robot drives to the start of an outline, starts the recording and drives the
outline, the map is now centred on the robot with about 8 m of ground across its shorter side; the whole map comes back
when the robot stops (`SyncMap`, `FOLLOWED_PHASES`).

Version 1.32.9 (265): **A failed outline no longer leaves the robot recording.** 2026-12-02 10:41:18, after "Outline
interrupted", the recording cancel was queued 1 ms before the sync STOP, and the STOP purged the BLE queue: the cancel
was never written and the robot stayed in its recording state (31). On a failure the sync now stops the robot first and
cancels the recording after (`MapSyncRunner.fail`, as `halt` already did). A sync started while the robot is still in a
recording state (left by an earlier attempt) abandons that recording before it drives (`recordingLeftOver`, event
`map_sync_leftover_recording`). Tests: `MapSyncRunnerTest`.

Version 1.32.10 (266): **A recorded loop starts on a straight stretch.** 2026-12-02 10:54, sync of "DL zone 1": the robot
stood at the sharp south corner where the previous attempt stopped, and the loop began on its vertex nearest to the
robot, that corner. The robot turned hard before its heading was settled, swung 0.18 m outwards and stopped 7 s later
("Robot outside the navigable area", outline interrupted). The start of a loop, and the join onto it, now go to the
nearest point with less than 20° of turn over 1 m on each side (`MapSyncPlanner.straightStart`), long sides being split
every 0.25 m so their middle can be chosen; a corner only when the outline has no straight stretch. Tests:
`RollingTurnGuardTest`, `MapSyncTest`.

Version 1.32.11 (267): **A Bluetooth stall no longer loses a synced outline.** 2026-12-02 11:01, 11:15 and 11:18 (and
once more after), the outline of "DL zone 1" was abandoned on a GATT timeout: one robot write left unconfirmed for
1.5 s, on 2.4 GHz and on 5 GHz alike, the link back within seconds and the robot still in its recording state. An outline
interrupted by a link failure is now resumed: the sync waits up to 20 s for the link with the robot still recording,
then drives the rest of the outline from the robot's projection on it, up to 10 times per outline
(`MapSyncRunner.traceRecorded`, `MapSyncPlanner.remaining`, `RobotBle.linkFailureCount`, events `map_sync_link_wait`,
`map_sync_resume`). Any other stop (corridor, bumper, user) still abandons it; the robot more than 0.5 m off the outline
is not resumed. **Find and test** on the pilot no longer opens a second session when this phone is already piloting
through that gateway (the gateway held it 8 s then refused it, "a pilot is already connected", shown as a failure), and
the empty "Gateways on this Wi-Fi" list explains that the announcement may not cross between a router's 2.4 GHz and
5 GHz networks. Tests: `MapSyncRunnerTest`, `MapSyncTest`, `GatewaySearchTest`.

Version 1.32.12 (268): **A zone recorded by driving keeps its overlap with the existing zones.** The new DumbyLuba
zone was the driven outline minus the existing zones, so a zone driven over the edge of its neighbours was saved edge
to edge with them (2026-12-02, "DL zone 1" against Area D, Area B and Area E), and the map sync,
which keeps the robot's outer side half a chassis plus 15 cm inside the outline, recorded it smaller still. Overlapping
zones navigate better between each other than narrow passages: the new zone is now the whole driven outline (outer side
of the chassis), overlap included; it is refused only when it adds nothing to the existing zones
(`DrivenRecording.zone`). Enlarging an existing zone is unchanged. Tests: `DrivenRecordingTest`.

Version 1.32.13 (269): **No popup for a Bluetooth stall that the link gets over.** 2026-12-02 11:35, joystick driving:
one write left unconfirmed for 1.5 s, the link back 2 s later with the gateway's STOP confirmed by GATT, and two
notifications each time: CRITICAL "Unexpected stop · BLE queue saturated" (heads-up popup) and INFO "Link restored". A
stop caused by the link (link closing or not ready) during joystick driving or a supervised move now raises "Unexpected
stop" only if the link is not back within 10 s (`RobotAlertCenter.linkStop`, event `alert_link_stop_deferred`); a gateway
STOP confirmed by GATT is reported in the status line only, without a notification. Unchanged: a gateway STOP that could
not be confirmed, a link loss during a mowing route (not resumed), and a bumper contact are still alerted at once; a
lasting loss raises the outage alerts. The three `RobotBleManuelTest` cases that used self-check 25 without a bumper bit
as a collision (ignored by the joystick since 1.32.5) now press the bumper, and the off-map event wording is updated.

Version 1.32.14 (270): **A new zone starts recording outside the existing zones.** 2026-12-02 11:46, sync of "DL zone 1"
(recorded by driving, overlapping its neighbours since 1.32.12): the robot was sent to start on a straight stretch inside
"Area E" and refused with error -1122, "A new perimeter cannot be added inside the task area". The firmware accepts a
zone that overlaps the others only when its recording starts outside them. The start of a zone and the join onto it now
go first to points of the outline at least 0.35 m outside every existing zone of the robot (the element a corrected zone
replaces excepted), then to straight stretches, nearest first (`MapSyncPlanner.insideTaskArea`, `START_OUTSIDE_M`); an
outline with no such point is refused before the robot moves. Tests: `MapSyncStartOutsideTest` (the field data),
`MapSyncRunnerTest` (its new zones now cross the lawn's edge instead of lying inside it).

Version 1.32.15 (271): **Joystick held back while recording by driving retraces the path and erases it**, as when
mapping in the Mammotion app. Reversing used to add the way back to the outline (only undone by "Erase 1 m"). With a
recording in progress and the joystick held straight back (sideways under a quarter of its travel), the robot reverses
towards a point 0.5 m back along the recorded trace and the trace is cut back to the robot as it goes; the robot does not
steer while reversing (sign never measured, as for the back-off): it pivots in place when its heading is more than 8°
off, then reverses again (`DrivenRetrace`, `ManualDrive.drivenCommand`, event `driven_retrace`). More than 0.6 m from
the last 3 m of the trace, or steering while reversing: plain reverse, nothing erased. The recording page's hint says
so. Tests: `DrivenRetraceTest`, `RobotBleManuelTest` (simulated drive, turn, drive, then held back).

Version 1.32.16 (272): **Narrow parts of a zone are kept in its synced outline.** The outline the robot drives for a zone
is the zone shrunk by half a chassis plus 15 cm, with its corners rounded to the chassis pivot radius (0.43 m); that
rounding also removes every part narrower than about 1.67 m. "DL zone 1" (2026-12-02) ends in a 1.65–1.8 m wide strip,
2.4 m long, which was left out entirely (its recorded outline stopped at y 1.69 against 3.81 drawn). The rounding radius
is now tightened, through 0.35, 0.3 and 0.25 m down to 0.2 m, only when a wider one would lose more than 0.5 m² of the
zone (`MapSyncPlanner.trace`, `MIN_ROUNDING_M`, `ROUNDING_LOSS_M2`): the strip is now driven up to y 3.44 (36.6 m²
recorded instead of 34.4 of the 42 m² drawn), and the trace plan accepts it. Zones without a narrow part keep the pivot
radius. Map sync sweep (`MAPSYNC_SWEEP=1-100`): 37 failures against 34 with the former rounding, the draws changing in
both directions (bench timing); both well above the 35 in 300 recorded earlier, to be looked at.

Version 1.32.17 (273): **Pinch to zoom on the sync map.** The map of "Sync with the Mammotion app" can now be zoomed with
two fingers (0.5× to 20×, around the fingers), dragged to pan, and reset with a double tap; the zoom applies over its
framing (whole map, or the robot while it drives, 1.32.8) (`SyncMap`).

Version 1.32.18 (274): **Leaving the dock no longer fails on the robot's heading switching before it moves.** 2026-12-02
12:08, sync started on the dock: the robot published 173.5° on it for minutes (its stored dock pose, position type 4),
then 151° as the exit started with its position unchanged (live estimate, type 5), and the gateway refused the exit
("Robot not aligned with the exit axis (heading 151°, axis 174°)"). The heading at rest is now checked once, on the
first step; a later jump before the robot has moved is recorded as its heading jump and the envelope is checked along
the axis (`DockExit.step`). A robot crooked from the start is still refused; once moving, the exit corridor and the
direction travelled still stop a crooked exit. **Manual control**: the blades safety notice at the top is removed, the
"Mow while driving" checkbox says it. Tests: `DockExitLegTest`.

Version 1.32.19 (275): **Rolling turns checked as the robot makes them.** 1.32.7 checked a turn made while moving by a
straight sweep with the chassis already turned to the target bearing at the current position, a rotation in place the
robot does not make; near an edge it swung a corner into the reserve (map sync bench: outline round a 1 m tree, robot 3 cm
from the reserve, false "Robot envelope outside the safe corridor"). The footprint is now checked at 4 points along the
move, the heading turning from the real one to the bearing (`MapNavGuard.motionFailure`, `ROLLING_SAMPLES`). Map sync
sweep (`MAPSYNC_SWEEP=1-100`): 19 failures, against 34 to 37 before. The outline speed stays at ≈ 0.3 m/s: the Yuka mini
publishes its position once a second and the tracking measures its heading from the way travelled between fixes; at
≈ 0.1 m/s the sweep failed 41 draws in 100 (`TRACE_LINEAR`). `MapSyncBenchTest`: "recording under way" detected from
0.05 m/s.

Version 1.32.20 (276): **Phone-only zones can be renamed.** Map → corrections list: a "Rename" button on each DumbyLuba
zone opens a name box (40 characters). The new name is the one on the phone's map and the one given to the robot when the
zone is synced; the list label keeps its area with the old name replaced (`MapCorrections.renamed`). Until now the name
was only chosen when the recording was saved. `ZoneRenameTest`.

Version 1.32.21 (277): **A dock exit pushed round is stopped and not learned.** 2026-12-02 12:41: the Yuka mini ran into
the awning pole 0.6 m off the dock (not on the map) and swung from 155° to 190°, no rotation being commanded, until the
50 cm corridor stopped it; that exit then taught the dock line 170° (axis 140° → 155°, towards the pole). The straight exit
now compares the line travelled over its last 25 cm with the one taken once settled off the ramp (25–50 cm out), on
positions (the LUBA 2 recalibrates its published heading by 77–90° while rolling): beyond 20° "Robot turned by itself
during the straight exit", 2 s earlier on that log, and the exit is not learned (`DockExit.DEFLECTED_DEG`,
`DockExit.deflected`). The robot's own drift on the same dock, 9° (12:32), passes. `DockExitDeflectionTest`.

Version 1.32.22 (278): **The bend of a dock exit is logged, no longer a stop.** 1.32.21 stopped the straight exit when its
line bent more than 20°; on its own the Yuka mini bent 23° on the same dock (2026-12-02 12:54, 155° → 126°, nothing in the
way), as much as when the awning pole pushed it round (26–32°, 12:41): the angle cannot tell them apart. The bend is now
logged (`DockExit.bend`, `bendDeg` in `route_dock_exit` and the exit failures) and the 50 cm corridor, obstacle and envelope
checks still stop the exit. A stopped exit teaches the dock line only while none is learned for that dock (a dock just
moved): the pushed exit of 12:41 had turned the learned 140° to 155°, towards the pole. `DockExitDeflectionTest` (the
three exits of the day).

Version 1.32.23 (279): **Washing spot.** Manual control → "Washing spot": drive the robot to where it is hosed down and
"Save spot here" (RTK FIX, inside the mapped zones, not against a no-go zone: `WashSpot.refusal`); "Go to washing spot"
then drives it there by itself, blades stopped, as a move to a point (straight exit first when it is docked), with
"Stop" while it drives. Kept per robot in the map frame (`WashSpotStore`), so map edits and syncs keep it; shown on the
map as a blue dot ringed in white. `WashSpotTest`.

Version 1.32.24 (280): **Yuka mini size, narrow parts synced, docked heading, error -1101.**
- **Robot size of the connected model** (`RobotEnvelope.active`, set with `Geometry.useRobot` on the pilot and on
  connection in the gateway): the Yuka mini is 413 mm wide (data sheet 525 × 413 × 281 mm), not the LUBA 2's 513 mm. Its
  length is padded to 670 mm, 410 mm ahead of the position point, as where that point sits along the body is not measured.
  Every envelope check, plan and outline uses it; the robot drawing keeps its look. `SweepPatternTest`: area D
  sweep may now form two spirals (its innermost rings reach a narrow part).
- **Narrow parts synced like a recording by hand**: a zone outline split by a part only slightly wider than the robot is
  joined through it, in along one side and back along the other, along the shortest way through the part, its junctions
  rounded to 0.3 m (`MapSyncPlanner.bridged`, `gapPath`). The robot keeps 2 cm between its sides and the zone edges there
  (`NARROW_CLEARANCE_M`; a zone edge recorded in the Mammotion app is where the chassis side went), and the outline drive
  and its check use that 2 cm instead of the 5 cm of the moves (`PointPlanner.tracePlan` edgeM). "Area B" (0.52 m where
  its arms meet) is now offered. Map sync sweep: 18 failures in 100 (19 before).
  `MapSyncNarrowTest` (the real area B map, a dumbbell).
- **Robot drawn along its dock**: on the dock the Yuka mini publishes a stored 173.5° whatever way the dock faces; docked
  near the base it is drawn along the learned exit line (`DockedHeading`). `DockedHeadingTest`.
- **Error -1101** ("no channel between the charging area and a task area"): a warning, no longer a stop. 13:06 it came
  3 s after the app's own drive back to the base had replaced the refused Mammotion return, and stopped that drive.

Version 1.32.25 (281): **Zone outlines bent round the charging station.**
- A zone outline that would pass closer to the station than the sync keeps (its safety zone plus 15 cm, 1.17 m for the
  Yuka mini) now bends round it, its corners rounded to 0.3 m, instead of the zone being refused ("record it with the
  Mammotion app"). 2026-12-02 "Area B" reaches 0.7 m in front of the dock: its outline passed 1.0 m
  from it. `MapSyncNarrowTest.theAreaBOutlineBendsRoundTheDock`.

Version 1.32.26 (282): **Zones recorded by driving synced where they were driven.**
- A DumbyLuba zone recorded by driving (its outline is the outer side of the chassis) is now driven again for the
  Mammotion map 2.5 cm inside it, its corners rounded to 0.2 m: the robot centre retraces the driven path. It was
  driven 15 cm further in with the pivot radius at the corners, like a zone edited on the phone: 2026-12-02 "Area C"
  (42.0 m²) became a 32.4 m² Mammotion zone. `MapSyncNarrowTest.aDrivenZoneIsRetracedWhereItWasDriven`.

Version 1.32.27 (283): **Dock exit line learned from a joystick drive off the dock.**
- Driving the robot straight off its dock with the joystick (positions within 8 cm of a straight line over the first
  1 m) now sets the learned exit line, dropping the exits kept before: it is where the person wants the robot to
  leave (`ManualDockExit`). 2026-12-02: the dock was pinned down and driven off by hand, but the line kept the mean of
  the exits made on the loose dock, as only the app's own exits taught it. `ManualDockExitTest`.

Version 1.32.28 (284): **Dock exit line kept across map changes.**
- **Exit line kept across map changes** (`BaseStore`, key `dock-exit`): it was stored with the map geometry, so every
  sync started a new, empty one (140°, 184°, 207° and 156° stored for four versions of the same map). It still only
  applies within 0.4 m of where it was learned. `DockExitKeptAcrossMapsTest`.

Version 1.32.29 (285): **"Charging station moved" named on the map.**
- Self-check 29 (published by the Yuka mini on docking, 2026-12-02 16:35, dock pinned down in a new place) showed as
  the generic "Robot protection active": the panel now says the charging station moved and to set its position again
  in the Mammotion app (`SelfCheck.STATION_MOVED`).

Version 1.32.30 (286): **A zone made smaller is replaced by deleting the old one first.**
- The firmware refuses a recording started inside the zone being replaced, not only inside the other zones (2026-12-02
  16:44, -1122: "Area B" made smaller, its whole new outline inside the old one). The recording now
  starts outside the old zone when the outline leaves it; otherwise the old zone is deleted first, its corrected
  outline kept on the phone as a zone drawn there (`AddedZone.driven = false`, retraced 15 cm inside like an edited
  zone) until the new one is recorded, so a failed recording leaves it to create on the next sync.
  `MapSyncRunnerTest`: zone made smaller, failure after the deletion; the replace tests grow their zone by 1 m.

Version 1.32.31 (287): **Deleting a zone first only once shown, what goes with it kept on the phone.**
- 2026-12-02 16:54-16:57: 1.32.30 deleted "Area B", "Area F" and "Area C" before
  recordings that then failed (link lost, -2804, -2801, stopped by the user), and seven passages went with them.
- A zone is only deleted before its recording when the sync listed it (`SyncItem.deletesFirst`, shown as a warning on
  the item and in red in the start dialog, with what lies inside it); a run where the robot map changed since fails
  instead, deleting nothing.
- Elements the robot removes with a deleted zone are kept on the phone at once (zone, no-go zone, passage), each removed
  once recorded again; single-point elements cannot be driven again and are only logged (`map_sync_lost_kept`).
  `MapSyncRunnerTest`.

Version 1.32.32 (288): **The gateway watches the robot's camera during automatic drives.**
- 2026-12-02 16:56: during a map sync the mower drove into the car; its ultrasonic slots stayed at 0 and only the lift
  (-2801) and tilt (-1004) stopped it.
- The gateway phone, with the Mammotion account signed in on it, takes the robot's front camera stream while the pilot
  runs a route, a drive to a point or a map sync (frame `VISION` 0x62, capability `vision`; never for the joysticks,
  the obstacle learning or the firmware's own mowing), and runs EfficientDet-Lite0 (COCO, int8, `assets/vision`, LiteRT
  interpreter 1.4.2) on it 5 times a second (2.5 then 1 at thermal levels 2 and 3).
- A person, animal, vehicle or piece of furniture close ahead (lower part of the frame or a large share of it, middle
  60 %), seen in 2 of the last 3 frames, stops the robot from the gateway over Bluetooth, the gateway's own tracking
  included, and the pilot ends its drive with a critical alert (`vision_stop`); the frame is kept in `files/vision`
  (last 30). Once the stream has shown an image, 1.5 s without a new one while driving stops it too.
- The stream is kept 2 min after a drive so the next one starts with the view up; the gateway home screen has the
  switch and the watch's state. `ObstacleWatchTest`.

Version 1.32.33 (289): **Gateway crash from the camera watch fixed; dock exit refused against an old dock heading.**
- 2026-12-02 19:26 and 19:30: the first drive with the watch on crashed the gateway app (the model bundled in 1.32.32
  gives raw anchors, `[1, 19206, 90]`, not detections), taking the robot's Bluetooth link with it: route tracking lost,
  then -2804. The bundled model is now EfficientDet-Lite0 with its own detection post-processing (TensorFlow Lite task
  library), whose outputs are checked and run once on a blank frame when it loads; outputs go into buffers sized from
  the tensors. Any failure of the detector turns the watch off with its reason on the gateway screen instead of
  stopping the app.
- 19:26: "Robot not aligned with the exit axis (heading 154°, axis 174°)": with the dock pinned down, the robot
  publishes 154° on it, on the 156° line learned from the joystick, but was checked against the 174° it published
  before. At rest it is now accepted when within 10° of either. `DockExitRestHeadingTest`.

Version 1.32.34 (290): **Camera watch: no "stale" stop at the start of a drive.**
- 2026-12-02 19:39: the map sync stopped 9 s into its first drive as "no image": a frame left from the previous stream
  made the watch live as it armed, and the new stream's first image was still on its way. Only a frame displayed after
  the arming makes the stream live now, and the gap allowed between images is 2.5 s (1.5 s).
- The pilot read the stop's text with the gateway's prefix ("stale ahead (150 %)"): the prefix is removed. A drive to
  a point stopped by the camera ends with that reason (the sync reported "StandaloneCoroutine was cancelled").
  `ObstacleWatchTest`.

Version 1.32.35 (291): **Outline resumed after a link loss no longer refused on its first check.**
- 2026-12-02 19:45: "Area B" was being recorded when a Bluetooth stall on the gateway closed the link;
  the outline resumed 4 s later and stopped at once ("Robot outside the navigable area"): with the heading not yet
  confirmed, the position check used the rotation centre projected 8 cm along that unconfirmed heading, off the narrow
  strip along the outline, while the published position was on it. Until the heading is confirmed by motion, the
  published position is checked.

Version 1.32.36 (292): **Camera watch: far objects no longer stop the robot.**
- 2026-12-02 19:52: the shed 15 m away, high in the frame ("truck", 50 %), stopped the "Area B"
  outline: a large box alone counted as near. The camera sits close to the ground with the horizon near mid-frame, so
  an object now blocks only when it reaches the lower 40 % of the frame. `ObstacleWatchTest`.

Version 1.32.37 (293): **Map sync joins the outline where the robot needs the least turning.**
- 2026-12-02 20:05: the join onto "Area B" took the nearest outline point, 27 cm away at 90° from the
  robot's heading, on the sloping gravel of area C; 7 pivots each slid the robot about 10 cm downhill while it
  chased the point, until the 60 cm pivot-slide limit stopped the sync. The join now weighs the pivot to face the
  point, the pivot onto the outline there and the distance (40° per metre); a point nearer than 50 cm is only taken
  roughly ahead. `MapSyncJoinTest`.

Version 1.32.38 (294): **A gateway drive waits for the robot's camera stream to settle.**
- 2026-12-02 21:25: the first pivot of the map sync was refused by the robot with -2804 ("control delayed due to poor
  Bluetooth connection") 2 s after its camera stream went live for the gateway's obstacle watch; the only other -2804
  the pilot ever logged (19:30:56) was also within 2 s of a stream start. While the watch wants the stream, a gateway
  route tracking now holds its start until the stream has been live for 3 s (at most 10 s, then it drives anyway).

Version 1.32.39 (295): **Headlamp on for automatic drives in the dark.**
- 2026-12-02 21:30, after dark with the headlamp off, the map sync drove the robot into the garden cart: the gateway's
  camera watch had nothing to see. A route, drive to a point or map sync now switches the headlamp on when the sun is
  less than 2° above the horizon at the robot's position (robot GPS, else the garden position), and off again a minute
  after the last drive, only if the app switched it on. `DriveLampTest`.
- The outline join of 1.32.37 ranked every outline point by its turns, which on the map sync bench chose a join that
  took the robot out of the safe corridor (and misread an unwrapped heading, -928°). The join is nearest first again;
  only a point nearer than 40 cm (the bench joins at about 50 cm) that needs a pivot of more than 20° to face is
  put after the others.

Version 1.32.40 (296): **The headlamp also comes on when the camera image is too dark.**
- A cloudy evening darkens before sunset: during a drive, two frames in a row darker than a mean luma of 45/255 make
  the gateway send `vision_dark` and the pilot switch the headlamp on (once per drive, never off on a bright image,
  which the lamp itself makes). `ObstacleWatchTest`, `DriveLampTest`.
- The app no longer switches the headlamp off a minute after the last drive: the robot's docking switches it off once
  docked (user's choice).

Version 1.32.41 (297): **Headlamp button on the Manual page.**
- Service → Manual now has a Headlamp group: one button switches the robot's headlamp on or off, with its state (read
  when the page opens or the robot connects), like the map's side button.

Version 1.32.42 (298): **Headlamp at full brightness.**
- The manual headlamp switch leaves the Yuka mini's lights dim, idle or driven by the app (the robot reports 100 %).
  2026-12-02 22:48, user watching: once a Mammotion task has run (a return to base), the lights light fully, and stay
  full when switched on again after the task is stopped. Switching the headlamp on (Manual page, map button, automatic
  drive lamp) with the robot idle and off its base now starts the official return, cancels it as soon as the robot
  reports the return state, then switches the lamp on; once per connection. While a drive runs, or on the base, the
  plain switch is sent.

Version 1.32.43 (299): **Black screen on the gateway phone.**
- The gateway's lit screen stands out in the garden at night. After a minute without a touch the whole app is covered
  in black, system bars hidden and backlight at its minimum; a touch brings the screen back (that touch does not reach
  the button under it). The camera watch keeps working: the video view stays composed under the black layer. On by
  default; "Black screen when idle" in the gateway settings. `NightScreen`.

Version 1.33.1 (301): **The camera watch no longer takes shadows for a bench.**
- 2026-12-03 08:28, a map sync stopped a metre off the base on "Furniture ahead (52 %)" with the path clear: the
  roof's striped shadow on area B bricks was a "bench" from 38 % to 97 % of the frame height, flat on the ground.
  A person, vehicle, large animal or piece of furniture close ahead must now also reach above the horizon (47 % of the
  height) by at least 0.3 of its depth below it; the real bench of 2026-12-02 21:54 (9 % to 60 %) still stops the
  robot. Cats, dogs, birds, balls and pot plants keep the plain rule. `ObstacleWatchTest`.

Version 1.33.2 (302): **A camera stop now gives its own reason when a map sync fails.**
- A drive stopped by the camera during a gateway-tracked join (2026-12-03 08:37) ended the map sync with "StandaloneCoroutine
  was cancelled" instead of the camera's reason: Kotlin's `CancellationException` is an `IllegalStateException`, so
  the catch meant for gateway tracking failures took the drive's own cancellation (run at once by `Main.immediate`)
  as a failure and recorded it first. The cancellation is rethrown there, in the contact back-off and in the mowing
  protection pause.

Version 1.33.3 (303): **A map sync goes round a chair the camera sees on the outline.**
- 2026-12-03 08:37, the camera rightly stopped the join onto "Area B" in front of an outdoor chair
  standing on the zone's edge. The user wants the boundary to go round such things. The gateway's stop now carries the
  object's box (`label|score|left|top|right|bottom`); for a fixed kind (bench, chair, couch, pot plant, fire hydrant)
  the pilot places it on the ground from the robot's position and heading, the box's bottom edge below the horizon
  and its width (`VisionGround`, camera height and field of view estimated, ±30 %), and saves it as a local obstacle
  ("Chair seen by the camera", 0.2 m margin), or grows the saved one it overlaps. People, animals and vehicles are
  never saved.
- Sync outlines of zones bend round local obstacles as they do round the charging station: each is cut out at its
  exclusion radius plus the chassis half-width and the trace gaps, the bite rounded.
- A drive of a sync item stopped while the camera saved an obstacle no longer ends the sync: the robot stops, the
  recording is abandoned, the item is planned again round the obstacle and driven again, twice at most per sync.
  `VisionGroundTest`, `MapSyncRunnerTest`, `MapSyncTest`.

Version 1.33.4 (304): **The camera watch only stops a robot that drives; outlines leave room to turn round an obstacle.**
- 2026-12-03 10:32, the camera saw a chair along area B outline and the sync planned the outline again round it, but
  the drive check refused it ("chassis collision"): where the outline curves round the obstacle the front corners
  swing out to the turning reach (0.46 m on the Yuka mini), not half the width. Outlines now keep the turning reach
  from obstacles (`MapSyncPlanner.obstacleClearanceM`); replayed on the garden's map, the outline is accepted.
- A sync planned again round an obstacle starts facing it: the gateway now only acts on what the camera sees while
  the robot drives (moved 15 cm within 2.5 s, `MotionTrack`); standing still or pivoting in place is not stopped.
  The stream, staleness and headlamp checks are unchanged.

Version 1.33.5 (305): **Phone notifications only while mowing.**
- User, 2026-12-03: the notifications are annoying and useless when the robot is not mowing (overnight on the dock:
  "Prolonged BLE loss", "Gateway disconnected" every few minutes). Alerts now reach the phone's notification shade only
  while a mowing is attempted or under way (native Mammotion task, local mowing from its start to its end with its
  returns to charge, route that cuts) and for 2 minutes after it ends, so a refused start or a stop is still reported.
  Otherwise they are only kept in the app's notification list (bell), never posted later. Drives, surveys, recharges
  and map syncs post nothing. `LocalNotificationsTest`, `MowingAlertsTest`.

Version 1.33.6 (306): **Gentle turns while recording an outline.**
- The 10:49 sync of "Area B" was abandoned at a bend: the robot turned at the protocol maximum (450,
  ≈ 50 °/s, the pilot's speed setting being 100 %), its casters swung the chassis 20 cm off the line and the footprint
  left the zone. User: travel as slowly as possible along outlines. While recording, the rotation is now capped at 100
  (≈ 11 °/s), `MapSyncPlanner.TRACE_ANGULAR`. The forward speed stays capped at 180: slower made the tracking worse with
  the Yuka's 1 Hz positions. `MapSyncSweepTest` at 100 % speed: 18 failures in 100 draws before, 4 after (none while
  recording); 70 gave 10, 50 gave 48.

Version 1.33.7 (307): **The outline replanned round furniture is driven again.**
- 2026-12-03 18:49: the camera stopped the robot at area B furniture, the chair was saved and the outline of "Area B"
  bent round it, but the drive back to its start was refused at once ("Robot not ready (MODE_READY=11
  expected)"): the robot still reported its recording state (31) for a second after the cancel, and the map sync accepted
  the recording state before any of its drives. It is now only accepted before the outline itself; the approach waits
  for READY (11 was reported 1 s later).

Version 1.33.8: the refusal shown for self-check 25 now says what the Mammotion app calls it, "outside the task area",
instead of "Collision lock after a contact".
- 2026-12-03 18:56: the robot was stopped on area B, beyond the mapped zones, and "Recharge" was refused with
  "Collision lock after a contact", though nothing had touched it. The message now says the robot is outside the task
  area (or held after a contact) and to drive it back onto a mapped zone with Manual control or carry it to the dock.

Version 1.33.9: the gateway's camera no longer stops the robot for furniture it has already saved and the plans go round.
- 2026-12-03 18:54: area B chair stopped a map sync, was saved, and the outline of "Area B" was
  planned again round it; the retry stopped again for the same chair beside the path (the camera's band ahead is
  wider than the plan's clearance). The pilot now hands the gateway its saved obstacles with the camera watch's arming
  frame; a chair, bench, couch, pot plant or hydrant the camera places on one of them is passed. Anything new, moved,
  living or a vehicle still stops the robot, as does furniture when the position or heading is unknown; the bumper is
  unchanged. The gateway's camera card counts the furniture passed this way.

Version 1.33.10: "Leave the station" works again when the gateway tracks the routes.
- 2026-12-03 22:14: "Leave the station" stopped at once with "Route interrupted: Failed requirement.", robot still on
  the base. Before leaving, the route's first segment is sent ahead to the gateway; leaving the station has no segment
  and the cut-out of the first one requires at least one. Nothing is sent ahead for it now.

Version 1.33.11: the gateway's camera no longer stops the robot for a "bird".
- 2026-12-03 22:23: a twig on the gravel, lit by the headlamp, was a "bird" (54 %) and stopped the map sync of "Area B"
  on area C; a real bird flies off long before the mower reaches it. The same sync drove
  past the saved area B chair without stopping (1.33.9).

Version 1.33.12: the gateway's camera stops the robot for a pot the model calls a "vase", and saves it like furniture.
- 2026-12-03 22:29: during the map sync of "Area B" the robot pushed a large pot on a wheeled saucer
  at a bend of area C; neither the camera nor the bumper (the saucer rolls away) stopped it, only the corridor
  check did. Run on the frame afterwards, the gateway's model scored the pot "potted plant" 0.26 to 0.46 and a bucket
  beside it "vase" 0.48. "vase" now stops the robot and is saved as an obstacle the outlines go round.

Version 1.33.13: drives ride out a short pause of the robot's reports; front caster reminder.
- 2026-12-04 morning, in daylight: four drives from the dock (map sync, washing spot) were abandoned before the robot
  moved, each within 1–3 s of its front camera starting from cold: robot reports stopped for 4.7–4.9 s ("Robot state /
  Position missing or stale") or the robot ignored the exit commands for 3 s ("Station exit stuck for 3 s"). The same
  drive went through a minute later with the stream already up. The gateway's tracking now stops the robot and waits up
  to 8 s for the reports (twice per tracking at most, blades OFF only; `report_stall_hold` events) and gives the robot 6 s
  to start moving off its station before the 3 s blockage rule applies. `ReportStallTest`.
- 2026-12-04 09:34: recording an outline, the robot turned right at 8°/s for 3 s while steered fully left, then would not
  pivot left: the front casters were clogged. Every drive (gateway, map navigation, local tracking) now notes a robot
  turning at least 6° against a sustained steering command for 2 s (`caster_drift`); after 3 such drifts the same way
  in 14 days (at least 3 in 4 of them) a "Front casters to clean" alert is raised (notification only while mowing, as
  every alert), and Service → Maintenance shows the drifts with a "Casters cleaned" button. `CasterDriftTest`.

Version 1.33.14: station exit falls back on the Mammotion leave-dock while the robot charges.
- 2026-12-04: on its station and charging (89–94 %), the Yuka mini ignored the app's exit commands (10:48:29, 11:26:41,
  11:28:01, "Station exit stuck"); fully charged (09:33) or not charging (11:00) it drove off. After 3 s without the robot
  starting to move, still on its charging contact, the gateway now sends the firmware's one-touch leave-dock once, writes
  nothing while the firmware drives it off (20 s and 1.5 m at most), then carries on with the straight exit once the robot
  is off the contact and still (`dock_leave_pile` events). The pilot still never sends a native base exit
  (`ExternalNavigationPolicy`); chosen by the user. `PileLeaveTest`.

Version 1.33.15: live camera on the sync screen.
- User, 2026-12-04: the map sync screen shows the robot's front camera under the progress, as manual control does
  (same view: "Show camera" when hidden, full width with a hide button when shown), to watch the outlines being driven.

Version 1.33.16: no code change to the sync outlines (documentation of the obstacle clearance).
- User, 2026-12-04: the "Area B" outline dodged the pots against the wall by almost 1 m from their
  centre, nearly cutting the 2 m wide area B in two; the camera showed area B clear. Half the chassis plus 5 cm in
  place of its turning reach was refused by the drive check ("chassis collision at segment 75", the front corners
  just before the bend), so `MapSyncPlanner.obstacleClearanceM` keeps the turning reach. Instead, on the phone, the
  saved pot was moved back against the wall and the chair and pot margins set to 10 cm.

Version 1.33.17: the map correction editor shows the mower live.
- User, 2026-12-04: while editing an area's boundary point by point, show where the mower is, so points can be set
  from where it actually stands (the sync outline brought it too close to the round planter by area B channel).
  `MapCorrectionEditor` takes the robot pose from telemetry and draws it as a dot with a 45 cm heading line, above the
  map and under the boundary handles.

Version 1.33.18: drive the mower from the map correction editor, and boundary points snap onto it.
- User, 2026-12-05: editing a boundary by driving the mower a few metres, then moving a point onto it, is fiddly with
  a fingertip, and switching to the manual page between points is slow. The editor now has a "Drive the mower" button
  that opens a compact joystick deck (same supervision tick and stop rules as the manual page; leaving the editor stops
  the robot), and a point dragged within 28 dp of the mower lands exactly on the mower's position.

Version 1.33.19: the sync can drive a zone's points exactly, for edges placed with the mower.
- User, 2026-12-05: "Area B" was corrected by driving the mower and dropping each point on it, yet the
  sync still said a part was narrower than the robot. The sync takes a zone edge as the physical edge and drives half a
  chassis plus a margin inside it; points dropped on the mower are already its centre line, so the channel the mower
  fits through came out 0.36-0.40 m wide. Each zone on the sync page now has "Edge placed with the mower: drive it
  exactly" (kept on the phone, `MapSyncExact`): the trace is the points themselves (`MapSyncPlanner.exactTrace`), and
  the drive checks see that zone as its points plus half the chassis (`exactGround`). Other zones are unchanged.

Version 1.33.20: exact outlines bend round the station and saved obstacles; clearer sync refusal with the mower off.
- 2026-12-05, "Area B" with "drive it exactly": its east end is 0.65 m from the charging station and
  0.22 m from furniture the camera saved, and its west corner was refused as "chassis collision during the turn". The
  exact trace now replaces the part inside each station or obstacle disc by an arc of it (the rest stays on the points,
  `MapSyncPlanner.exactTrace`), and the drive checks give a mower-placed zone the chassis turning reach beyond its
  points, not half a width (`exactGround`).
- User: with the mower switched off the sync page said writing to the robot map is reserved for a validated LUBA 2. Nothing
  is selected then; the model check now applies to a known robot only, and the page asks to connect the robot.

Version 1.33.21: the sync drives every zone's points exactly by default.
- User, 2026-12-05: "drive it exactly" should be the default, the edge being the path the mower took while its boundary
  was driven. Every zone is now traced along its points; the phone keeps only the zones switched back to the inset trace
  (`MapSyncExact.loadInset`), and the drive checks of the sync widen those exact zones by the chassis turning reach.

Version 1.34.1: exact outlines curve their sharp corners instead of pivoting on the edge.
- 2026-12-05 11:42, "Area B" driven exactly: at the retaining-block corner (-11.2, 2.9) the robot
  pivoted from 343° to 89° on a point of the edge and its chassis corners went up the blocks. 1.33.20 had widened the
  ground of exact zones to the chassis turning reach, which hid that pivot from the drive check. The ground is back to
  half a chassis beyond the points (`MapSyncPlanner.exactGround`), and each convex corner turning more than 25° is
  replaced by an arc inside the zone of the turning reach, in chords turning at most 12° (`filleted`): the robot drives
  round the corner, as it was driven when its points were placed. Concave corners keep their point.

Version 1.34.2: mower-placed outlines keep their corners; only a corner the robot cannot turn on is curved.
- 1.34.1 curved every sharp outward corner, which would cut the corners off the zone the robot mows (user, 12:2x: not
  all corners need smoothing). The exact trace is the points again; when the drive check refuses a spot, the corners
  within 0.5 m of it are curved inside (`MapSyncPlanner.filleted` with the refused position read by `refusedAt`), up to
  8 times, and the sync page says how many were curved.
- The drive check's ground for such a zone adds the chassis as it stood at each point, facing the way it came and the
  way it left (`exactGround`): the mower was there when the point was placed (user, 12:13: the route is where the mower
  already drove). Not its whole turning circle, which hid the pivot onto the retaining blocks at 11:42. With it,
  "Area C" (inward corner at (-4.46, 21.03)) and "Area F" pass with their points unchanged.

Version 1.34.3: the join onto a mower-placed outline uses the outline's own edge gap.
- 2026-12-05 12:26: "No safe way to join the outline from here" right after reaching the start of "Area B". The join
  checks (`firstDrivable`, `driveExact`) kept the 5 cm edge gap of ordinary moves while the outline
  itself is checked and driven with 2 cm (`MapSyncPlanner.NARROW_CLEARANCE_M`): once 1.34.1 stopped widening the
  ground of mower-placed zones to the turning circle, no join ending on their points passed.

Version 1.34.4: a join onto the outline may start from where the robot stands.
- 2026-12-05 12:28 (1.34.3): still "No safe way to join the outline from here". Reproduced with the pilot's map and
  corrections: the robot stood 13 cm outside the mower-placed edge of "Area B", where the move to the
  start left it, so even its own position was "outside the safe surface" and all 60 joins were refused. The join checks
  (`firstDrivable`, `driveExact`) add the ground under the chassis where it stands (`MapSyncPlanner.standingGround`):
  the nearest join, the move onto it and the outline from there then pass.

Version 1.34.5: 10 cm of slack round the ground of mower-placed zones.
- 2026-12-05 12:34 (1.34.4): the turn, the join and the start of the recording worked; 1 s later the tracking stopped,
  "Robot outside the navigable area", the robot 5 cm beside the first edge and 8 cm short of its start. The ground
  allowed half a chassis beyond the points only, leaving the robot centre 5 mm of play. `exactGround` adds
  `MapSyncPlanner.EXACT_TOLERANCE_M` (0.10 m) for positioning and tracking (user: the buffer should be wider than half a
  width), still well short of the turning circle that hid the pivot onto the retaining blocks.

Version 1.34.6: a turn the robot refuses (-2804) on the way to the outline is tried again.
- 2026-12-05: 10 of the 12 moves to the start of "Area B" since 11:51 stopped on -2804 at the first
  turn on the spot. The gateway's start traces (`gateway-log.jsonl`) show the same gentle ramp (150, then about 230,
  310) written every 130-280 ms and confirmed in 31-74 ms in the refused and the accepted turns (12:26, 12:34), twice
  refused 50-60 ms after the first command: not the link, not a stall. The command timestamps are not it either (robot
  clock 2.3 s behind the pilot's, near the gateway's). The sync now tries the move to the start and the join again,
  after 3 s, up to twice (`MapSyncRunner.retryRefusedTurn`, test `aRefusedTurnOnTheWayToTheStartIsTriedAgain`).

Version 1.34.7: manual controls on the sync page.
- 2026-12-05, user: it is tiresome going in and out of screens to move the robot and try again. "Drive the mower" under
  the sync map opens the compact joysticks of the map correction editor (`CorrectionDrivePanel`: supervision ticked,
  releasing both joysticks stops the robot), out of the scrolling list so its scroll does not fight the joystick. Hidden
  while a sync drives the robot.

Version 1.34.8: "I am supervising the robot" lasts 5 minutes after the last joystick input.
- 2026-12-05, user: tiresome to tick it again every time. The tick is shared by every manual control screen (manual
  page, map correction editor, sync page, recording by driving) and kept 5 minutes after the last input, each input
  renewing it (`SupervisionLease`). Unticking ends it at once; once it lapses the box shows unticked and the joysticks
  are locked until it is ticked again. Tests: `SupervisionLeaseTest`.

Version 1.34.9: mower-placed edges are no longer bent round saved obstacles, and an outline cut in two is refused.
- 2026-12-05 13:30: with area B remapped clear of every obstacle (user: the mower should trace it exactly and only
  learn the obstacles are there), the sync still bent "Area B" round a camera detection by the
  retaining blocks; its 0.92 m disc cut the channel and only the larger piece, the north arm (15.8 of 38.9 m), was kept
  without a word. `exactTrace` bends round the charging station only, and refuses an outline its clearance cuts in two.
  The camera does not stop for saved furniture and the bumper stays; the drive check still refuses an outline through
  an obstacle's own disc (radius + margin), naming it. Test: `anOutlineCutInTwoIsRefusedNotTrimmed`.

Version 1.34.10: the flat-ground reference accepts a gateway mounted at any tilt.
- 2026-12-05: "Phone tilted by more than 30°" refused the reference, but the gateway has to be mounted steeper. The
  reference is rotated back to the vertical whatever the holder's angle, so only a phone nearly upside down (beyond
  170°) is refused now. Test: `aSteepHolderIsStraightenedToo`.

Version 1.34.11: Pause / Resume on the sync screen.
- 2026-12-05, user: a pause/resume button on the sync screen. While moving to an outline or driving it, Pause stops the
  robot where it is and keeps the recording (the robot stays in its recording state, as through a link failure);
  Resume drives the rest from where it stopped (refused, naming the distance, if the robot is no longer on the line).
  Paused on the way to an outline, the drive controls come back; paused while recording they stay hidden, as moving the
  mower would be recorded. Test: `aPausedOutlineResumesFromWhereTheRobotStopped`.

Version 1.34.12: a spin on the spot the robot ignores is asked again twice before giving up.
- 2026-12-05, user: rather than waiting 6 s for a turn on the spot that does not happen, repeat the request after 3 s,
  wait another 3 s, try again, then give up. `PivotStall` now answers RETRY after 3 s without 10° of rotation: the
  tracking (gateway `LegRunner` and pilot `RouteOrchestrator`) stops for 0.4 s, logs `route_turn_retry`, and starts the
  spin again from standstill with its ramp. After the third 3 s without rotation the turn is given up as before ("Turn
  blocked"). A spin that turns, or a drive forwards, gets its retries back. Tests in `TurnStartTest`.

Version 1.34.13: the sync with the Mammotion map starts down to 20 % battery.
- 2026-12-05, user: battery limit for mapping 20 % rather than 40 %. A sync now starts above 20 % (was 40 %) and its
  drives stop below 15 % (was 35 %).

Version 1.34.14: a sync drive stopped by the camera's lost image is waited out and tried again, 3 times.
- 2026-12-05 14:41, user: the move to "Zone" failed on "Gateway camera: no image for 2.7 s" right after leaving the
  dock; it should wait and retry 3 times before failing. The sync now waits 5 s and tries the drive again (move to the
  start, join, or the rest of the outline from where the robot stopped, recording kept), up to 3 times per element,
  then fails as before. Logged as `map_sync_camera_retry`. Test: `aLostCameraImageIsWaitedOutAndTriedAgain`.

Version 1.34.15: "Set the station here" for a charging station the robot found moved (self-check 29).
- 2026-12-05, user: rather than setting the station again in the Mammotion app, this app should do it. The "Charging
  station moved" panel's button now sends `todev_reset_chg_pile` (value 1; never used by PyMammotion, first tried here),
  only with the mower on its station and charging. Success once a report after it no longer shows self-check 29; the
  station position the robot reports is logged before and after (`station_reset_start` / `_done` / `_failed`). If 29
  stays for 20 s, the panel says to use the Mammotion app.

Version 1.34.16: "Set the station here" also in the Charging station dialog.
- 2026-12-05, user: the button was nowhere to be found. The robot reports self-check 29 (station moved) for only about
  a minute after docking (14:35:16-14:36:16, 14:52:38-14:53:38), so the protection panel that carried it was gone.
  The map's Charging station dialog now offers "Set the station here" whenever the robot is on its station; its
  progress and result have their own status (`stationResetStatus`).

Version 1.34.17: the gateway camera no longer stops for an object beside the route.
- 2026-12-05 15:44, map sync of "Zone": the camera stopped the mower for the parked car on the left of the frame; user:
  it had already gone past where it would have collided. The gateway leg
  (`LegRunner`) publishes its route ahead (2.5 m, `PathAhead`); a stopping object placed on the ground from its box
  (near edge, 0.5 m deep, across its width) that stays half a width + 10 cm away from that route is ignored. No known
  route or position: every object in the band ahead stops as before. The 15:44 stop itself still happens: by the
  camera's (uncalibrated) estimate the car was 7 cm from the mower's side, the route bending left towards it.
  Tests: `PathAheadTest`.

Version 1.34.18: camera calibration.
- 2026-12-05, user agreed to measure the camera after the 15:44 car stop: how the front camera sees the ground was
  estimated (0.15 m high, 0.10 m behind the bumper, 75° vertical field, horizon at 47 %). Camera page → "Camera
  calibration": four marks on the ground (0.5, 1.0 and 1.5 m straight ahead of the bumper, then 1.0 m ahead and 0.5 m
  to the right), each tapped in the live view, give the horizon, camera height × focal length, lens position and
  horizontal focal length (`CameraGeometry.fit`). Saved on the pilot and sent to the gateway after the saved obstacles
  in the camera watch frame (`#`), used to place camera detections (`VisionGround`, `PathAhead`). Tests:
  `CameraGeometryTest`.

Version 1.34.19: the sync asks again when the robot does not move on the way to the outline.
- 2026-12-05 16:15, user: the sync fails after 3 s without retrying. The move to "Area C" stopped on "Presumed
  blockage: no translation for 3 s": the robot was asked to drive forward (not turn) and stayed at exactly the same
  spot in two runs, no bumper contact. Only -2804 refusals and the camera's lost image were tried again. That stop is
  now tried again too, twice, 3 s apart (`MapSyncRunner.retryRefusedTurn`, `map_sync_stall_retry`). Test:
  `aRobotThatDoesNotMoveOnTheWayToTheStartIsAskedAgain`.

Version 1.34.20: the move to a new zone's start no longer plans over that zone.
- 2026-12-05 17:02, user: the sync still fails to go to the start of "Area C". The move was refused with "No safe
  path to this point" (shown only as "drive refused": the same refusal twice left the status line unchanged). Replayed
  on the phone's map: correction 28 (16:50) gave the pending Area C zone a spike overlapping Area A, too thin to
  drive through; the planner then saw the two zones as linked and found that link unreachable. Without correction 28,
  or without the Area C zone, the same move plans (3.6 m). A zone being created is not in the robot yet and its
  outline is where the move ends: it is now left out of the approach's planning (`MapSyncPort.driveTo(unrecorded)`,
  `NavigationRunner.startMapNavigation(unrecorded)`). A refused drive reports the planner's reason
  (`NavigationRunner.lastRefusal`).

Version 1.34.21: the sync tries another start on the outline when the robot will not go to the first.
- 2026-12-05 17:24, user: the move to the start of "Area C" failed again (the robot would not spin on the spot to
  face it: no rotation in 3 tries of 3 s); if it fails, the start should be moved elsewhere to see whether it goes.
  After a refused or blocked turn, no translation or no path to the start, the sync now starts the outline elsewhere:
  at least 1.5 m from the starts already tried, outside the existing zones, on a straight stretch, needing the least
  turning from where the robot faces, then the nearest (`MapSyncPlanner.otherStart`); twice at most
  (`map_sync_other_start`). Tests: `aStartTheRobotWillNotTurnToIsMovedAlongTheOutline`, `anotherStartIsTheOneTheRobotFaces`.

Version 1.34.22: the gateway's battery shows the current going in or out.
- 2026-12-05, user: the gateway charge display should also show how many amps are going in, as the pilot sees it.
  The gateway reads Android's battery current (µA, or mA on some phones; sign set from the plug as makers differ) and
  sends it in its health frame after the acceleration (a block with age -1 when there is none). Shown next to the
  battery on the gateway's own tiles and on the pilot's "Gateway on the robot" strip, tiles and summary line:
  "+1.23 A" charging, "−0.35 A" draining. Tests: `GatewayCurrentTest`.

Version 1.34.23: the gateway current sits beside the battery level.
- 2026-12-05, user: the amps should be next to the battery charge as a simple +/-X.XXA, not under it. The battery
  value reads "81 % +0.39A" (pilot strip and tiles, gateway tile, summary line); the label below is back to
  "Battery · plugged in".

Version 1.34.24: the sync restarts the gateway's link to the robot when the robot ignores its drives.
- 2026-12-05 18:22-18:25, user: the sync still fails to start. After a camera stop (cat) at 18:21:20 the robot
  ignored every gateway drive (-2804, then spins and straight drives with no movement at all, at three starts),
  while the joystick had just worked. Same pattern as 13:44-14:34, cured each time by restarting the gateway app.
  The gateway now drops and reopens its Bluetooth link to the robot on the pilot's request (`GatewayProtocol.RELINK`,
  capability "relink", `GatewayRobot.relink`, the pilot told as for a lost link and reconnecting as usual). The sync
  asks for it once per element when the robot ignores the move to the start (no rotation, no translation, -2804),
  then tries the same start again, then other starts (`MapSyncPort.restartRobotLink`, `map_sync_relink_result`).
  Test: `aRobotIgnoringDrivesGetsItsGatewayLinkRestartedOnceThenTheSameStart`.

Version 1.34.25: a robot inside the zone being synced stays inside it on the way to the start.
- 2026-12-05, user: if the mower is inside the area it is syncing, it should not take a shortcut outside that area
  to get to the starting point (Area C: its edge is raised pavers the mower struggles to climb). Since 1.34.20 the
  move to the start of a new zone planned without that zone, so it took straight lines beyond the map. With the robot
  inside the zone's outline, the move is now planned on that outline alone, no-go zones and obstacles kept
  (`MapSyncPort.driveTo(within)`, `NavigationRunner.startMapNavigation(within)`). Robot outside it: as before.
  Test: `aRobotInsideTheZoneBeingSyncedDrivesToTheStartInsideIt`.

Version 1.34.26: front gate stops; RTK loss notifications optional, off by default.
- 2026-12-05, user: another stop like the washing spot for the front gate: the robot drives there and the app sends a
  notification to open the gate; and a second stop outside the gate on the way back to the dock, with the same
  notification on arrival. Manual control → "Front gate": "Front gate (inside)" and "Outside the gate", each saved
  where the robot stands (RTK FIX, not in a no-go zone; may be beyond the mapped zones), "Go there" drives to it blades
  stopped (move to a point). Reached within 0.6 m: notification "Open the front gate" / "Robot outside the gate"
  (`AlertKind.GATE_OUT`, `GATE_IN`), posted even outside mowing and with sound at every arrival
  (`AlertKind.ALWAYS_POSTED`). Amber markers on the map. Tests: `GateSpotTest`, `LocalNotificationsTest`.
- RTK loss notifications are now their own setting (Notifications → Outages → "Notify RTK loss"), off by default
  (`OutageAlertSettings.rtkEnabled`).

Version 1.34.27: the gateway camera no longer stops a map sync recording for fixtures outside the outline.
- 2026-12-05 19:33, user: the camera stopped the Area A recording for a "suitcase" (69 %) that was the utility box; the
  outline had been drawn round it. Two causes: during a recording the pilot drives the robot itself, so the
  gateway had no route ahead and its beside-the-route filter ([PathAhead], 1.34.17) never ran; and even with the route,
  the box sat about 25 cm from the outline's sharp corner, within the camera's distance error.
- The pilot now sends the gateway the route ahead of the drives it tracks itself (at most every 0.7 s) and, during a
  recording, the outline being recorded (VISION frame, after the camera geometry). A fixture placed entirely outside
  that outline no longer stops the recording: the user drew round it (`PathAhead.outside`). People and animals
  (`ObstacleRules.LIVING`) still stop it wherever they are. The gateway's Camera page counts both kinds of skipped
  objects. Replayed on the 19:33 trace: the box lies outside the outline at all three positions before the stop.
- Going round an object is still not done while recording: it would bend the recorded boundary.

Version 1.34.28: a stale or missing robot position is waited for instead of ending the drive at once.
- 2026-12-05 19:58, user: the Area A recording stopped on "Position missing or stale in automatic mode" (last position
  3 s old; a write through the gateway also went unconfirmed for 1.5 s and dropped the link); it should wait at least
  10 s for an update. The pilot's own tracking (map sync recordings, moves to a point, map routes) now holds like the
  gateway's: blades OFF, stale reports stop the robot once (zero setpoint, then one a second on an empty queue) and are
  waited for up to 12 s, then the drive carries on (`ReportStall` in `NavigationRunner`; events `report_stall_hold`,
  `report_stall_hold_end`). Hold raised from 8 s to 12 s, and 3 holds per drive instead of 2, on the gateway as well.
  Through the gateway during such a drive, a write is now given 12 s to be confirmed before the link is dropped
  (`KeepaliveLoss.GATEWAY_HELD_MS`). Blades turning and the joysticks keep the strict 2 s / 1.5 s limits.

Version 1.34.29: an outline recording left running in the robot is abandoned instead of blocking the joystick.
- 2026-12-05 20:04, user: every manual drive was refused with "Robot not ready". The 19:58 Area A recording was
  abandoned as the link dropped, so its cancel never reached the robot: it came back in state 31 (recording) and the
  joystick only accepts 11 or 20. Now, when the robot reports a recording state while no map sync, drive or gateway
  tracking of the app is using it, the pilot sends the cancel itself (event `recording_orphan_cancel`), on entering
  that state (including at connection) and again at each joystick press refused for it. The joystick refusal now
  names the state and says the recording is being abandoned.

Version 1.34.30: a zone can be recorded through plants.
- 2026-12-05, user: Area A's eastern end has plants weeping to the ground; the sync will likely stop there, but that
  strip must be mowed all the same. The camera has read foliage as "potted plant", "chair" and "bench" several times.
  Sync page, each zone: "Plants over the edge: drive through them" (off by default, kept per zone,
  `MapSyncPlants`). While such a zone is recorded, the gateway camera stops only for people, animals and vehicles
  (`ObstacleRules.ALWAYS_STOP`); plants, pots and furniture do not stop it (VISION frame flag after the outline; event
  `map_sync_plants`; counted on the gateway's Camera page). Bumper contacts and the robot's own sensors still stop it.

Version 1.34.31: the sync page's per-zone switches stay visible after a sync attempt.
- 2026-12-05, user: the setting could not be found. The "drive it exactly" and "drive through plants" switches were
  hidden on every card showing the result of the last sync run (failed or done) until the page was reset; they now show
  whenever no sync is running.

Version 1.34.32: the "drive through plants" switch also ignores plants the camera already saved as obstacles.
- 2026-12-05, user: that section could not be synced until the plants were ignored, a catch-22. At 20:16 (1.34.29,
  before the switch) the camera stopped the Area A recording at the weeping plants and saved them as an obstacle at
  (5.3, 15.3); the sync bent the outline round it and refused it ("Route outside the safe surface"), and every later
  plan did the same, switch or not. For a zone with the switch on, obstacles learnt only from camera stops on plants or
  furniture (`MapSyncPlants.cameraFixture`) are now left out of its outline, of its drivability check and of the
  recorded drive's plan; obstacles from people, animals or vehicles, and those measured or placed by hand, are kept.
  Other zones and the mowing still go round them. Test: `MapSyncPlantsTest`.

Version 1.34.33: the sync list is checked again when a zone's "drive through plants" switch changes.
- 2026-12-05 20:27, user (screenshot): Area A still showed "The robot cannot drive this outline: Route outside the
  safe surface" with the switch on. The list was only recomputed on a map, correction or "drive it exactly" change, so
  the refusal computed with the camera's plant obstacle stayed. Replayed on the phone's map, corrections and obstacles
  with that obstacle left out, Area A's outline has no refusal.

Version 1.34.34: no "Charging station moved" panel for the minute after docking.
- 2026-12-05 20:36, user: after sending the mower to recharge, "Charging station moved" pop-ups showed and one would not
  dismiss after pressing its button. The robot reports self-check 29 for about a minute after each docking and clears it
  by itself (12:57:58 → 12:58:59, 20:36:26 → 20:37:26); the panel's "Set the station here" was pressed 7 times, each
  reset "failing" because 29 stayed until that minute was over. Now 29 is only shown once it lasts more than 90 s
  (`SelfCheck.STATION_MOVED_SETTLE_MS`, `RobotUi.stationMovedSince`), and the panel's button is disabled while a station
  reset is in progress. Test: `StationMovedSettleTest`.

Version 1.35.1: a robot left beside the edge of a narrow zone can start mowing from there.
- 2026-12-05 23:3x, user: all areas synced, but the app refused to mow one of the new ones: "Link unreachable: Zone
  6751996490808270160 → Zone 6751996490808270160. No safe local link". The simulation from the base passed; the start
  from the robot did not. The Yuka mini stood where the sync had left it, 14 cm inside the zone's narrow west tip and
  facing along the edge: no full spin fits there, and the straight escape ahead only reaches the tip. The escape
  (`RobotRoute.escapePoint`) may now begin with a partial turn whose sweep stays inside the zone, then go straight to
  the nearest spot where the robot can spin (here 13.5° right, then 0.5 m), and starts its search at 0.2 m. The centre
  check of that escape is left to the chassis sweeps, since a centre closer to the edge than half a chassis always
  fails it. Test: `StartBesideEdgeTest`.

Version 1.35.2: mowing while driving down to 15 % battery.
- 2026-12-05, user: change the 30 % limit for manual mowing to 15 %. "Mow while driving" (blades on with the joysticks)
  is now refused, and its blades stopped, at 15 % or below (`ManualDrive.BLADE_BATTERY_FLOOR`, was 30 %). The joystick
  with blades stopped keeps its 5 % floor; the blade test keeps 30 %.

Version 1.35.3: "Mow while driving" starts the blades at the tick and keeps them on until unticked.
- 2026-12-06, user: the blades should spin up as soon as the box is ticked and stay on; needing joystick input hardly
  worked at all. The blades were run by the joystick loop: on at the first input, verified OFF at every release of
  both joysticks, so each pause in driving stopped them. They now have their own loop (`ManualDrive.mowSession`), started
  by the tick: manual mowing mode, discs once state 20 is seen, renewed every 500 ms, whether or not a joystick is
  held. Releasing the joysticks only stops the wheels (zero speed, no STOP: `stopManual(keepBlades = true)`).
  Unticking, the STOP button, leaving the page, any guard (battery ≤ 15 %, stale state, protection, bumper, robot
  state, link, another activity) or the supervision lapsing (5 minutes without input) gives the verified blade OFF and
  unticks the box. Ticking needs "I am supervising the robot" ticked; the box can be ticked or unticked while driving.
  Tests in `RobotBleManuelTest`.

Version 1.35.4: with the blades on, "I am supervising the robot" lapses after 30 s without input instead of 5 minutes.
- 2026-12-06, user: drop the 5-minute limit to 30 s if the blades are spinning. While "Mow while driving" runs, 30 s
  without a joystick input (a held joystick counts; ticking the box starts the count) stops the blades with the
  verified OFF, unticks the box and the supervision, and says why (`SupervisionLease.BLADES_DURATION_MS`,
  `SupervisionLease.idleMs`). Blades off, the 5 minutes are unchanged. Test:
  `blades on, 30 s without input stops them and unticks the supervision`.

Version 1.36.0: a mowing stopped by a passing fault resumes by itself, goes round what the camera sees, and is driven back into its task area.
- 2026-12-06, user: many passing faults out the front ended the mowing instead of it waiting and retrying. Area A,
  08:30–09:18: about 30 interruptions, two thirds of them passing faults (9 "Gateway camera: no image for 2.5 s", 2 "No
  camera image" from the gateway tracking, 3 "Link closed", 3 GATT timeouts, a stale robot report), each resumed by hand
  within seconds. Such an interruption (`TransientResume.transient`) now waits for the link to be back and settled, the
  robot reporting and still for 3 s, then resumes from the saved progress like "Resume"
  (`RouteOrchestrator.planFieldResume`): up to 3 refused starts within 3 minutes, and at most 5 automatic resumes in a
  row without 2 m of mowing between them, then an alert leaves it to the user. A camera obstacle, contact, protection,
  pause or STOP is not resumed; STOP, the robot's STOP button, a pause or the joystick cancels the wait. Tests:
  `TransientResumeTest`. Bench tests changed accordingly: `RobotBleDockResumeTest` and `RobotBleSecuriteTest`
  (reconnection itself still resumes nothing; the field resume does, after the settle).
- 2026-12-06, user: a camera obstacle should not end the mowing either; the mower should go round it where possible. A
  camera stop during a tracking handed to the gateway no longer ends the mowing (`RouteOrchestrator.noteVisionStop`,
  `CameraStop`): an object the camera places on the ground becomes a mission obstacle bypassed like a contact (segment
  deferred to the end when no bypass fits; fixed kinds still saved as before); a person or animal waits 10 s, an object
  it cannot place or a lost image 5 s, then the route resumes from where the robot stands, at most 12 times per mowing.
  Tests: `CameraStopTest`.
- 2026-12-06, user: a robot outside the area being mowed should be driven back inside automatically instead of showing
  errors. A start or resume with the robot beyond its zones (self-check 25, bumper and lift clear) first drives it,
  blades OFF, to the nearest place 40 cm inside its zones and clear of no-go zones (`PointPlanner.backInside`,
  `RouteOrchestrator.startOrDriveIn`), waits for the robot to lift 25, then starts. A robot still held in manual mode
  after a dropped link gets blades OFF (leaving manual mode) before the automatic resume. Test: `OffMapLatchTest`.

Version 1.37.0: in the sweep pattern, resumes, recoveries, bypasses and missed bits are joined by rolling curves instead of pivots.
- 2026-12-06, user: missed bits took many pivots before the mowing went on; in sweep mode a pivot should be the last
  resort, approximate start points being fine. Area A, 09:30–09:40: 8 to 19 pivots a minute in one spot, each
  recovery link starting and ending with a pivot. With the sweep pattern (`Preview.rollingLinks`), every join built
  during the mowing tries a rolling curve (`RollingLink`) from the robot's heading first, pivots in place staying the
  fallback: the resume and start link (`RobotRoute.missionEdges`), meeting the first pass at its start or up to 1.5 m
  along it (`RobotRoute.rollingEntry`); the links between deferred portions (`RobotRoute.spanRoute`) the same way; the
  return link; trajectory-exit and border-contact recoveries (`DriftRecovery.plan`), where an entry up to 2.5 m further
  on competes and each pivot costs 30 s (`DriftRecovery.ROLLING_WINDOW_M`, `ROLLING_PIVOT_S`); and obstacle bypass links
  (`ObstacleBypass.repair`). Pilot only: the gateway follows the curves it is given. Tests: `DriftRecoveryTest` (sweep
  rejoin without pivot, portion met after its start).

Version 1.37.1: gateway Wi-Fi counted as weak from −80 dBm instead of −70 dBm; a camera stop whose message was lost in a Wi-Fi cut pauses instead of interrupting.
- 2026-12-06, user: −77 dBm is not weak; weak should start at −80 dBm. One limit, `GatewayHealth.WIFI_WEAK_DBM` (−80
  dBm), for the "gateway Wi-Fi weak" warning, the weak-Wi-Fi hint of outage messages, the Wi-Fi label of the gateway
  tiles (fair down to −79 dBm) and the setup check at the base. The Bluetooth placement check of the gateway phone on
  the robot is unchanged. Tests: `GatewayHealthDisplayTest`, `GatewayHealthStoreTest`, `SetupCheckTest`.
- 2026-12-06, user: a 2.6 s camera image loss still interrupted the mowing; it should pause and see whether things
  recover. 10:14: gateway Wi-Fi cut 10:14:08–11, the camera stream stalled with it, the gateway's camera stop event was
  lost and only the outcome "No camera image for 2.6 s: stopped until the view is back" arrived: the mowing was
  interrupted and resumed 8 s later by the field resume. The outcome's own text (lost image, or "Truck ahead (69 %)") is
  now recognised (`CameraStop.aborted`): pause of 5 s and resume from where the robot stands, inside the route. Test:
  `CameraStopTest`.

Version 1.38.0: "Seek weeds" route mode, for sparse weeds on gravel: a quick scout while the camera maps them, then a short cut over each one left.
- 2026-12-06, user: asked for a mode that goes after tall, sparse weeds regardless of the planned route, for the gravel
  area out the front where every existing mode is inefficient. Chosen with the user: scout then visit, blades on
  throughout, 20 mm cut height out the front, so anything sticking up counts.
- Scout: `CoverageMode.SEEK`, planned as Sweep (`TurnStyle.SWEEP`, rolling links) with passes `WeedSeek.SCOUT_SPACING_M`
  (2.5 m) apart, one perimeter loop, a single height, no coverage minimum; `Preview.plannerLabel` `WeedSeek.SCOUT_LABEL`.
- Gateway: with `PathAhead.seekWeeds` (new field of the VISION frame), each analysed frame is also searched for green
  plants on the gravel (`WeedScan`: 64×48 grid, excess green, lawn/hedge-sized blobs dropped), placed on the map from the
  foot of the blob (`CameraGeometry`) with their height and sight direction, and sent once a second
  (`GatewayProtocol.WEEDS_EVENT`). Plants do not stop the robot in this mode, as for a zone recorded through plants.
- Pilot: `WeedSeek.WeedMap` merges the sightings (within 30 cm, closest weighing most), keeps those inside the zone and
  out of no-go zones, at least the cut height tall and seen twice. At the end of a round (`RouteMission.seekRoundEnd`),
  weeds the robot's trail went over are marked cut; the others get a straight cut along the line they were seen on (long
  enough for the camera's distance error, clipped to the safe surface), ordered nearest-first by rolling curve, as a
  new visit round started from where the robot stands, without going home in between (`RobotRoute.missionEdges` ends
  seek rounds in the field). Up to 3 visit rounds; then home (`RobotRoute.homeEdges`) and docking.
- Both phones must be updated (gateway: weed spotting; pilot: the mode). Tests: `WeedScanTest`, `WeedSeekTest`,
  `RobotBleWeedSeekTest` (bench: scout, 4 weeds reported, 2 driven over, the 2 others visited, home and charging),
  `MowingTaskSettingsTest`.
- Manual control: Back returns to the screen it was opened from (map or home) instead of always home
  (`AppNavigation.manualFrom`, `openManual`, `parent`); the same for recording a zone. Test: `AppNavigationTest`.
- Adjacent selected zones (within 5 cm of each other) are planned as one area (`ZoneMerge`): passes run across the
  shared edge instead of each zone being mowed on its own with turns at the common border. Zones with holes, or a
  merged plan that would only be partly reachable, fall back to zone by zone. Test: `ZoneMergeTest`.
- Temporary faults resumed on their own (camera, link, transient protections) no longer show the mowing report or a
  critical notification: the report is held while the field resume runs and dropped once it succeeds; it is only shown
  (with the alert) if the resume gives up (`RouteOrchestrator.passingFault`, `RobotAlertCenter.linkStop`).
- No more pivots on the spot while mowing (user: the Mammotion app turns in about five points to avoid pivoting; the
  mower should not turn more than 25° on the spot). On blades-on ranges (`PathFollower.rocking`, `LegSpec.rocking` for
  the gateway): corners and U-turns are made by short arcs (35 cm radius) alternately backwards and forwards, each
  turning at most about 22°; a robot more than 25° off its line mid-pass steers back along an arc, even past where it
  meant to start, and only turns by strokes beyond 60°. A stroke with no room (obstacle, edge of the safe surface) or a
  robot that does not move after 24 strokes falls back to the pivot as before. Transits to and from the station keep
  their pivots. Both phones must be updated. Test: `RockingTurnTest`.
- Driving and photos from a computer over adb (`diagnostics/AdbDriveReceiver`, `DUMP` permission so only the adb shell
  can send it): joystick pulses of at most 1.5 s through the on-screen joystick's guards, then STOP; camera frames saved
  with the robot pose (`files/captures`). For gathering pictures of an object to teach the camera.
- "Manual control stopped" pop-up only while "I am supervising the robot" is ticked: a refusal or a stop with nobody at
  the joysticks (robot driven over adb) only updates the status line and the log (user: the pop-ups only matter while
  someone is driving the mower).

Version 1.39.0: garden cart model on the gateway, watch only: it logs what it sees during drives, nothing steers on it
yet.
- 2026-12-06, user: asked for the cart to be learnt as something to drive round rather than stop for. The COCO detector
  reads the foam-wrapped cart as a bicycle or bench at most 0.41. A one-class model (`CartDetector`,
  `assets/vision/cart.tflite` + `cart_anchors.bin`, MediaPipe Model Maker MobileNet multi-avg 256 px float) trained on
  200 frames the robot took of the cart over adb (slab, lawn, pavers, paver edge) and 86 cart-free frames of the yard.
  Held-back frames: carts scored 0.69 and above, cart-free frames 0.59 at most. Raw outputs decoded on the phone (best
  anchor, sigmoid, exponential sizes); a model that fails to load or run is dropped and the obstacle watch carries on.
- Watch only: while the watch is armed, frames scoring 0.6 or more are saved with score, box and robot pose in
  `files/vision_cart` (`GatewayVision.cart`), counted on the gateway card ("Cart model (watch only)"), to measure on real
  mowing how often it fires on the cart and on anything else before it may steer. Gateway only. Test: `CartDetectorTest`.

Version 1.39.1: transit inside the zones being mowed mows; multi-point turns switched off after a loop on the gravel
area.
- 2026-12-06 15:07, "Seek weeds" on the gravel area, user: it looked stuck in a loop, pivoting back and forth. The
  multi-point turn of 1.38.0 overshot each 22° stroke (70–90°, heading known about once a second) and swung round its
  target for 30 s; the strokes' own travel then tripped the 60 cm pivot slide check, and each restart left the narrow
  strip's safe corridor within seconds. Rocking off (`PathFollower.ROCKING_ENABLED`, pivots as before 1.38.0) until the
  strokes are measured on the robot.
- 2026-12-06, user: transit inside the area being mowed should mow. `BladeContinuity`: any transit lying entirely inside
  the zones being mowed keeps the blades running: start → first pass, pass → pass, between touching zones, and the links
  built during the mowing (trajectory exit recovery, obstacle repair, resume: `BladeContinuity.links`, applied to every
  route the orchestrator follows). A run partly outside stays off as a whole; off near the base (safety circle, or the
  approach distance + 0.5 m: `MowingSimulation.bladeBase`), for escapes, back-offs and surveys. Tests:
  `BladeContinuityTest`, `RoutePlanningTest`.
- "Manual control stopped" after the 30 s blades-on idle still pops up (it unticks the supervision just before);
  `RobotBleManuelTest` covers the unsupervised refusal without pop-up. `AdbDriveReceiver` times from `Clock`.

Version 1.39.2: a camera stop during a pause of the mowing only extends the pause.
- 2026-12-06 15:40, gravel area: the gateway's Bluetooth queue saturated, the mowing paused 5 s ("resuming in 5 s"),
  and during that pause the gateway reported "no image for 2.6 s while driving" with the robot standing still. With no
  gateway leg running, the pilot took it as the end of the drive: mowing interrupted at 37 % with its report, then
  field-resumed. User: that should have been a pause, not a pop-up and failure. Pilot: while the mowing waits between
  two legs (congestion pause, camera pause, link coming back: `RouteOrchestrator.settle`), a camera stop is logged
  (`route_camera_stop_paused`) and the pause goes on. Gateway: the lost-image stop only fires while the robot moves (its
  positions of the last 2.5 s, now also read on every tick), not while it waits stopped.

Version 1.39.3: turns on a forward arc instead of on the spot.
- 2026-12-06 15:55, sloping lawn by the front (grassed-over gutter): pivots skidded downhill (60 cm, three stops),
  turned 174° against the steering, then spent a minute turning on the spot at (15.0, 19.7). User: the mower worked
  better driving forward while turning than turning on the spot. The multi-point turn of 1.38.0 is back as one
  continuous forward arc (`PathFollower.ROCK_FORWARD_ONLY`, radius 0.2 m at 100 units, ≈ 30°/s, 180° in about 6 s) on
  blades-on ranges: no reversing, so none of the back-and-forth of 15:08. No room ahead (zone edge, obstacle): pivot as
  before; an arc that does not turn falls back to a pivot after about 20 s. Test: `RockingTurnTest`.

Version 1.39.4: the mission stops at the front gate and waits for it to be opened; no arc turns by the base.
- User: a route going beyond the gate stop should pause there until the gate is reported open, and the same at the
  outside stop. A route going through the gate (it passes one gate stop within 1 m, then reaches the other directly:
  `GateCrossing`) is followed up to the point nearest the first stop (its edge cut there, indices unchanged), blades
  OFF, then waits: notification with a "Gate open" button (`GateOpenReceiver`) and a prompt over any screen
  (`GateWaitDialog`). Tapping either drives on along the same edge; STOP or pause end the wait. Going out it waits at
  the inside stop (room for the gate to open), coming back at the outside stop. Applies to the mowing, recharge returns
  and resumes (`RouteOrchestrator.followAll`); a move to a point does not stop at the gate yet. Test:
  `GateCrossingTest`.
- 1.39.3 bench: the forward arc of the first U-turn by the base slid 34 cm into the base safety zone and stopped the
  route. Arc turns within 0.6 m of that zone pivot in place instead (`ReturnDrift.BaseZone.tooCloseToTurn`), on the
  pilot and the gateway.

Version 1.39.5: restart the robot from the app.
- 2026-12-06 19:00–19:23, out the front: every route leg stalled from the start (robot error -2804, category MOTOR,
  "control delayed due to poor Bluetooth"; "no rotation in 3 tries"; "no translation for 3 s", whose back-offs and
  presumed obstacles the user saw as back-offs for no reason), pivots as well as forward arcs, while the joystick still
  drove it. Restarting both apps did not help; turning the robot off and on did. Gate event text: "stops inside/outside
  the gate".
- "Restart the robot" in Service → Maintenance (user, 2026-12-06): sends `MctlSys.todev_reset_system = 1` after a
  confirmation (`Commands.restartRobot`, `RecoveryActions.restartRobot`), only connected and idle. Never the factory
  reset field next to it.
- Gateway tracking on a slow Bluetooth link. User: suggested slowing the Bluetooth commands to the joystick's rate — the
  joystick only sends a move when the write queue is empty, while route legs queued a blade or bumper keepalive and an
  error query on top of a move every 200 ms; with the gateway on 2.4 GHz Wi-Fi out the front, those frames piled up
  ahead of the moves ("write queue saturated", robot error -2804, about 4 moves written in 3 s). Now, while frames are
  still waiting (`LegEnv.pendingWrites`), keepalives and error queries wait up to 600 ms
  (`LegRunner.LINK_BACKLOG_LATE_MS`) so the latest move goes first (moves already replace each other in the queue). The
  leg failure report adds `movesSent` and `deferredFrames`.

Version 1.39.6: gateway route legs carry the pilot's time; the live map greys the cutting left out of a part of the route.
- Gateway route legs carry the pilot's time. 2026-12-06 evening: every gateway leg stalled (robot error -2804 "control
  delayed", "refused to turn", back-offs from nothing) while the joystick and the pilot-driven back-offs worked, even with
  every move written in ~85 ms. The gateway phone's clock was 1.4 s behind the pilot's (no SIM; Android leaves drift under
  2 s alone) and the robot keeps the pilot's time; setting the gateway's clock to the pilot's got the robot moving at once.
  The pilot now puts its clock in its pings (8 bytes; an older pilot's empty ping still works) and the gateway stamps the
  commands it builds with it (`PilotClock`, `Clock.commandNow`, the fastest ping of the last 10 s).
- Live map of a part of the route. User: a 42–100 % mowing still showed the whole area's route — the mowing did start at
  42 %, but the cutting left out was greyed only before the start. While the robot mows, the cutting outside the run
  (part of the route, done before a resume) stays greyed (`MissionOutside`).

Version 1.39.7: the Route preview page shows the part of the route chosen.
- "Route preview" page of a part of the route. User: 78–100 % was selected — the page still drew the whole route. It now
  greys the cutting left out, marks "Start 78 %" (and the stop below 100 %), and says how many metres of cutting the
  part holds; time, recharges and distance stay those of the whole route, as the note says.

Version 1.39.8: a resume refused by today's map says what to do.
- Resume refused by today's map. 2026-12-06: after a map correction saved since the 77–100 % mowing started, every
  resume failed with "Chassis collision during the turn at segment 1 (-0.99 m, 33.81 m)" and nothing more. User:
  suggested that wording for the error — the error now says the route planned at the start no longer fits the current
  map, that resuming fails every time, and to start a new mowing of the same zones with "Part of the route" from the
  progress reached (97 % here) to 100 % (`RoutePlanning.stalePlan`); the check's own text stays in brackets.

Version 1.39.9: a start or resume with the chassis outside the zone backs it in first.
- Start or resume with the chassis sticking out of the zone. 2026-12-06 at 22:25: after a trajectory exit near (-0.9,
  16.8), the recovery back-off was cut short by a gateway Wi-Fi drop and the route stopped on a stale position; every
  resume was then refused ("Link unreachable … No safe local link") until the user drove the robot 1 m into the zone.
  User: hard errors until the mower was driven back in by hand, instead of the app doing it. A mowing started away from
  the base now backs the robot into the safe surface first (along its trail, otherwise straight behind, checked on the
  map — the same back-off as a recovery during the route) and plans from there (`DriftRecovery.startBackOff`, event
  `route_start_back_off`).

Version 1.39.10: straight back-off when there is no room to turn at the edge; no stop notification when the mowing resumes by itself.
- No room to turn at the edge. 2026-12-06 at 23:24:42 the robot coasted 0.5 m on towards the edge of Area D, nose
  out, chassis still inside but no room to pivot: the recovery and every resume failed ("Link unreachable: Area D →
  Area D") until the user drove it back in. User: the mower kept leaving the area being mowed, ending in hard
  failures until moved back by hand. The escape only drove ahead or pivoted; the recovery during the route and a start
  or resume away from the base now back straight off (heading unchanged, chassis checked) to the nearest point where the
  robot may turn, up to 2 m, and plan from there (`DriftRecovery.reverseEscape`, event `route_reverse_escape`).
- Stop notifications while the mowing resumes by itself. User: critical notifications still came for pauses that then
  resumed successfully (23:21:30: camera feed lost for 99.6 s, critical notification, mowing resumed on its own 9 s
  later). "Stopped by the gateway camera" and "Unexpected stop" raised during a mowing are held 20 s, longer while an
  automatic resume is waiting, then dropped if the mowing runs again (event `alert_dropped`) and posted otherwise.

Version 1.39.11: gentler steering on straight passes; envelope check along the commanded arc; back-off over a zone edge; longer camera waits.
- 2026-12-07 09:02–09:32, area A: on straight passes the heading swung 112°–167°, the turn reversing every 1.5–2 s
  (195 reversals, 44 % of the driving above 20°/s). User: the turns back to the line after a drift were too aggressive,
  worse on slopes, and the mowing looked like a drunk driver. The straight-line correction (1.5 s⁻¹, up to ≈ 25°/s)
  against a heading reported about once a second weaved with a 3.5–4 s period. On a straight line ahead (no bend within
  the curve window or just behind, the next corner over 0.5 m away, robot within 20° of the line): gain 0.9 s⁻¹
  (`PathFollower.STRAIGHT_STEER_GAIN`), at most 15°/s (`STRAIGHT_MAX_RATE`), the line rejoined over 1 m or 2.5 s of
  travel, and a slope trim (`SLOPE_TRIM_M`, at most 12°, reset after each turn) that holds the heading uphill of a
  steady sideways slip. Bends, curves, starts off the line and turn exits keep the full correction. The ESP32 firmware
  follower mirrors it (`gw_follow`), parity vectors updated in both tests. Pilot and gateway: update both phones.
- Pauses at every area border. User: the pause happened at the border of every area. None of the 50 gateway legs of
  09:02–09:44 ended normally: 45 stopped on "Robot envelope outside the safe corridor" or the deviation limit with the
  robot about 10 cm off its line. The gateway projects the chassis 1.5 s of travel ahead (≈ 0.7 m) along its current
  heading; weaving 10–20° off the line near a border, that projection crossed the zone's 15 cm physical tolerance while
  the steering was already turning back. The projection now follows the arc the steering commands (at most 30°:
  `LegRunner.PROJECTION_TURN_MAX_DEGREES`).
- Back-off over a zone edge. 2026-12-07 08:55–08:58, area A at (14.5, 17.4): the chassis slid over the zone's edge;
  every recovery and resume failed ("Back-off impossible: chassis outside the zone along the whole trail", "Link
  unreachable") until the user moved the robot. User: a back-off sometimes left the mower outside the area, and resuming
  then failed with errors about being outside it. When the usual straight reverse to a turning spot fails, it is tried
  with the chassis allowed 30 cm beyond the zones (`RoutePlanning.edgeTolerant`, no-go zones and obstacles unchanged),
  during the mowing and at a start or resume.
- Lost camera image. User: image-feed errors should wait longer or retry more before failing. The gateway stops after 4
  s without an image while driving (was 2.5 s: six stops in 30 minutes, each image back within seconds). Lost-image
  pauses have their own budget: waits of 5, 10, 20 then 30 s, given up after 8 in a row without 2 m of driving
  (`CameraStop.staleWaitMs`, `MAX_STALE_STREAK`), instead of counting towards the 12 camera pauses of a mowing; the
  status says "Camera image lost: paused, resuming in N s". A lost image reported between two legs (recovery being
  planned) no longer ends the mowing (09:24:02).
- Mowing reports of pauses that resumed. User: mowing reports said the mowing had failed when it had only paused and
  then resumed by itself (09:34:08 "Back-off blocked for 3 s", running again 8 s later). The report of a mowing
  interrupted by a fault (not STOP or pause) is held 20 s: dropped if the mowing runs again by then (event
  `mowing_report_dropped`), left to an automatic resume still waiting, shown otherwise.

Version 1.39.12: no stop before a zone border on the way to the area to mow.
- User: the pauses were not during mowing but on the way to an area, before crossing each area's border. 2026-12-07
  08:32–08:35, transit from the base to area A: stops on "Robot envelope outside the safe corridor" with the
  robot 3 to 18 cm off its line, each followed by a back-off. The gateway projects the chassis about 0.7 m straight
  ahead along its heading; where the route bends to cross into the next zone or through a narrow neck, that straight
  projection left the surface although the route did not. The check now also sweeps the chassis along the route itself
  over the same distance, shifted by the robot's current offset (`LegRunner.alongRouteClear`); the leg stops only when
  both projections leave the surface or the chassis already stands outside it. Gateway only.
- Return to recharge priced at the blades-off drain. 2026-12-07 10:15:41: the mowing headed home at 18 % from area A
  (low threshold 15 %): about 8 points priced for the drive back plus the 10 % reserve. The battery read 18 % for
  the whole five-minute drive and docking, after dropping a point every 12 s with the blades on. User: the estimate was
  far too high: the drive back used under 1 %. The drive back was priced at the mowing drain (blades running); it now
  counts 4 times that autonomy (`ReturnReserve.TRANSIT_AUTONOMY_FACTOR`), in the mowing and in the simulation. Pilot and
  gateway.

Version 1.40.0: exact mowing paths; front-caster transits and recoveries; map sync of mower-placed edges.
- Mowing from the dock without charging contact. 2026-12-07 17:02: the robot sat on the dock 8 cm off its point,
  turned 15° from its usual rest heading, battery falling; every start was refused with "Link unreachable: base /
  access → Area H". Only a charging robot left through the dock exit; otherwise the route was planned from the pose,
  which lies outside every zone. A robot inside the base safety zone and in its exit corridor now makes the same slow
  straight exit to the link point first, with no recharge wait (`RouteMission.offContactExit`); outside the corridor the
  start is refused with the corridor message (put it back on the base or move it away). Pilot only.
- No "sheep" stop on a patch of ground. 2026-12-07: a route round area A stopped on "Sheep ahead (61 %)", a box in the
  lower right corner of the frame (81–100 % of the height); user: there are no sheep here. A sheep is taller than the
  camera, so like a horse or a cow its box must now rise above the horizon (`ObstacleRules.TALL`). Gateway.
- 50 cm gap at zone boundaries when a Yuka mini records a zone in the robot. 2026-12-07: recording zones round the
  front, the robot left the safe area twice: at 17:38 the casters swung it 10° against its steering on a side (15 cm
  gap), at 18:04 its front corners (0.46 m from the pivot point) reached the edge in a corner pivot with the robot on
  its line (25 cm gap). User: at least 50 cm, the casters cannot track as closely as the LUBA. A robot with front
  casters now keeps 50 cm between its side and a zone's corrected outline (`MapSyncPlanner.CASTER_TRACE_MARGIN_M`),
  with no smaller fallback: an outline that cannot keep it is refused. The LUBA 2 and no-go zones keep 15 cm; zones
  recorded by driving and mower-placed edges are unchanged. Pilot only.
- No endless pivoting next to the end of a move. 2026-12-07 18:16: moving to the start of an outline at full turn
  speed, the robot stopped 0.2 m from the point and pivoted back and forth (heading 45–120°) for a minute until the
  user stopped it; with the heading measured once a second each turn overshot by about 30°. Within 0.4 m of the end of
  the last edge, three changes of turning direction now count as arrived (`PathFollower.NEAR_END_MAX_TURNS`), in the
  app and in the ESP32 gateway's follower. Pilot and gateway.
- Exact mowing paths (stage 1). User: some tight spots (a gutter, a culvert) can only be mowed when entered from one
  exact direction, or the robot can roll over on the side slopes. Record by driving has a new **Path** kind: the
  published points are kept every 5 cm, in driving order, and saved on the phone only (`AddedMowPath`, never a map
  shape, no corridor around it). The map draws it with direction chevrons, a start dot and an end bar. Map → Correct the
  map → Corrections → **Run** drives to its start with a move to a point, then follows it with the blades on
  (`MowPathRunner`, `ExactPathFollower`): pivots in place wherever needed, no envelope or corridor checks on the path.
  More than 10 cm off the line, the robot stops, pivots to face the point where it veered off, drives back to it, turns
  to the path's direction and carries on. A stopped run resumes from where it left the path, not from its start. Still
  stops on STOP, robot protections, lost link, RTK FIX lost for 20 s, blades not spinning, no progress for 30 s. Not yet
  part of zone mowings, and points cannot be edited on the map yet. Pilot only.
- Caster robots back off before turning after leaving the corridor. 2026-12-07 22:02: the Yuka mini stopped with its
  nose against retaining blocks (an edge marked Wall); its chassis was still inside the map, so the recovery rejoined
  from where it stood, starting with a pivot, and kept failing to turn against the blocks until the user paused it.
  Now a robot with front casters backs off along its trail first (`DriftRecovery.CASTER_BACK_OFF_M`, 30 cm when the
  trail allows), and only rejoins from where it stands when no back-off is possible. Pilot.
- Wider transits for robots with front casters. 2026-12-07: the Yuka mini's transits hugged the inside corner of a
  narrow choke point at the minimum margin and it kept hitting retaining blocks there. User: a slightly longer route is
  preferable to hitting them and getting stuck. A Yuka mini now plans its blades-off transits 75 cm from the outline
  (`CASTER_BORDER_CLEARANCE_M`, 50 cm before), centred through bottlenecks, and keeps its chassis side 35 cm further
  from boundary portions typed **Wall** (`WALL_TRANSIT_MARGIN_M`), as long as the route stays within 1.4 × the usual
  one + 3 m; otherwise the usual transit. LUBA routes are unchanged. Pilot.
- Map sync: a zone whose edge was placed with the mower is no longer refused because of saved obstacles near it.
  2026-12-08: obstacles saved beside such an edge refused its sync ("Route outside the safe surface"). The robot kept
  its older, smaller copy of the zone, and every mowing stopped at that edge with protection 25, "outside the task
  area". The exact edge is driven on its points and not bent round saved obstacles, so its drive check now ignores them
  too; the bumper and camera still stop the recording. Pilot.
- Map sync: when the mower stalls on its way to a start outside the robot's copy of a corrected zone (wheels turning,
  no progress), that copy is deleted first and the recording starts on the outline near the mower. 2026-12-08: the
  only part of the corrected outline outside the copy lay past a garden bed, and the mower drove into the bed twice.
  The corrected outline is kept on the phone as a zone to create until it is recorded. Pilot.
- Map sync: a zone edge placed with the mower is also recorded without the saved obstacles, in its plan and in the
  gateway's tracking, as its drive check already was. 2026-12-08: the mower reached the start of such an edge and the
  recording was abandoned at once with "Route outside the safe surface", from obstacles saved beside the edge. The bumper
  and camera still stop the recording. Pilot and gateway.
Version 1.40.1: map sync waits out a brief lift; no turn-round at the start of an outline.
- Map sync: a brief lift is waited out. 2026-12-08: the lift sensor (-2801) tripped for about a second while an outline
  was being recorded. The robot was level again a second later and still recording, but the sync abandoned the
  recording at once. A drive stopped by a lift the robot reported (on the outline or on the way to it) now waits up to
  60 s for the robot back on its wheels: not lifted, standing still, still recording for an outline. Then it carries on
  from where the robot stopped, 3 times per element at most (`MapSyncRunner.liftRetry`, `MapSyncPort.awaitLevel`). A
  robot still lifted, or no longer recording, after the wait fails the element as before. Pilot only.
- Map sync: no turn-round at the start. 2026-12-08: driven to the start of a mower-placed edge, the robot stopped
  11 cm short of it, facing along the outline. The join onto the outline then chose a start again. The points ahead
  were too near the robot's old copy of the zone, and the near ones needed a turn, so it took a start 0.6 m behind:
  the robot turned round, drove back, and turned round again before recording. A robot within 20 cm of the start it
  was driven to now records from there, or joins at that same start when it stands too near the old zone
  (`MapSyncRunner.AT_START_M`). Pilot only.
Version 1.40.2: a zone being replaced is deleted first rather than reached across.
- User: rather the zone deleted first than a failed sync, so that it can be mapped more efficiently. 2026-12-08: a
  zone made smaller had only one stretch of its outline outside the robot's old copy, where the robot accepts the
  start of a replacement (−1122). The robot entered 25 cm from the outline and drove 11 m across the zone to that
  stretch before recording. When the start outside the old copy is more than 3 m further from the robot than the
  nearest start, or there is none, the old zone is now deleted first and the outline started near the robot
  (`MapSyncRunner.FAR_START_M`). Its corrected outline and what lay inside it are kept on the phone until recorded
  again, as before. A run no longer fails when the whole outline lies inside the old zone and that was not shown
  before the start. The confirmation lists the zones this may happen to. Pilot only.
Version 1.40.3: the move to a zone deleted first plans again.
- User: the sync refused to move before recording again. 2026-12-08: the old zone had been deleted first, and the
  robot stood in another zone 6 m from it. The edge was placed with the mower, so its start lay on the outline itself,
  and that start was the only target. A point on a zone's boundary is never safe ground for the planner, so the last
  stretch was planned as off the map, in a straight line that passed a no-go zone or obstacle: "Navigation refused".
  The next sync failed the same way, with the zone left out of the planning as any zone being created. A start on
  the outline is now approached from 0.4 m and 0.25 m inside a zone (outside a no-go zone), square to the outline or
  along the bisector at a corner (`MapSyncPlanner.approaches`). A move refused with the zone being created left out
  is planned again with it counted as ground (`map_sync_approach_refused` `zoneLeftOut`). Pilot only.
Version 1.40.4: the map sync drives within the existing zones where it can, otherwise straight to the start.
- User: the sync should drive within existing areas if possible, otherwise go direct. 2026-12-08: the zone being
  recorded had lost its recorded passage when the robot deleted its old copy, and lay 6 m from the robot. Every move to
  its start was refused: "No safe path to this point" through the zones, and "The section beyond the map passes too
  close to a no-go zone or an obstacle" for the single straight section allowed beyond them. The move to the start of
  an outline now falls back, when the usual planning refuses it, to the cheapest way on a grid. A metre beyond the
  zones costs twice a metre inside them; no-go zones and saved obstacles are kept out with the chassis margin. Its
  corridor joins the planner's surface like a section beyond the map, shown dotted with the usual warning, at most
  30 m beyond the zones (`PointPlanner.plan` `direct`, also used by the replanning after a contact). Other moves are
  unchanged. Pilot only.
Version 1.40.5: a start the planning refuses is moved along the outline.
- User: the sync still failed. 2026-12-08: the start chosen lay in a narrow tip of the outline, overlapping a
  neighbouring zone. None of its approach points left room for the chassis, so every move to it was refused before the
  robot moved, the direct way included ("The section beyond the map passes too close to a no-go zone or an
  obstacle"). Only refusals of the robot itself (no turn, no translation, no path) moved the start elsewhere. A move
  refused by the planning now does too, and costs no driving, so up to 8 other starts are tried, each at least 1.5 m
  from those already tried (`MapSyncRunner.PLAN_REFUSED`, `PLANNED_STARTS`). Pilot only.
Version 1.40.6: an outline that leaves the safe area backs along itself and carries on.
- User: instead of failing, the robot should retrace back to where it should be and carry on syncing. 2026-12-08:
  10.7 m into a mower-placed edge, the robot drifted up to 17 cm outside it, heading 23° off the outline, and the
  footprint check stopped it ("Robot footprint outside the safe area"). The recording was abandoned. On that stop,
  and on the centre and corridor checks, the robot now backs straight to the outline 0.5 m behind where it had got to.
  It stays in its recording state: no manual-mode keep-alive, which would end the recording
  (`SafetyTestRunner.reverseStraight` `recording`). The back-off is refused when that point is not within 60° of
  straight behind the robot. The rest of the outline is then driven from there, 3 times per outline at most
  (`MapSyncRunner` `map_sync_back_along`, `MapSyncPort.backTo`). A back-off that fails abandons the recording as
  before, with its reason. Pilot only.
Version 1.40.7: the back-off along an outline lets the robot erase what it backs over.
- User: still failed rather than retracing and retrying. 2026-12-08: 1 m into the outline, the footprint check stopped
  the robot and the back-off along the outline began. Two seconds later the robot switched itself from recording (31)
  to "auto erase" (43): the firmware erases the recorded path the robot backs over. The back-off took that change for
  a protection and stopped ("Protection / robot state changed during the back-off"), and the recording was abandoned.
  State 43 is now accepted during that back-off (`NavConfig.ERASE_STATE`). The robot is then waited on for up to 15 s
  to record again before the outline goes on (`map_sync_back_off_done`). Pilot only.
Version 1.40.8: no off-map warning on the map sync's own moves.
- User: the warning that the mower was outside the mapped area was pointless, since the area was being mapped.
  2026-12-08: the map sync's move to the start of a zone not yet in the robot raised "Move to a point: … beyond the
  mapped zones … without border check". That warning is no longer raised while a map sync runs. The move is still
  logged (`point_off_map`) and its section beyond the map still shown dotted. Other moves are unchanged. Pilot only.
Version 1.40.9: one notification per failed map sync, none for a stop it retries.
- User: a critical notification about the lost gateway video feed, while the sync was only waiting to retry.
  2026-12-08: every stop of a map sync drive raised the critical "Unexpected stop" alert, even though the sync then
  waited and drove on. That covers a lost camera image, a lift, a refused turn, or the safe area left beside the
  outline. A drive's own stop no longer raises it during a map sync (`NavigationRunner.finishNav`, `stopNavTest`). The
  sync raises a single critical alert, "Map sync stopped: <reason>", when it gives up (`MapSyncPort.failed`). The
  alerts about an unconfirmed physical stop and a lost link are unchanged. Pilot only.
Version 1.40.10: a lift reported as a bare robot error is retried; the camera retry count starts again once the image is back.
- User: a hard failure, probably because the retry counter did not reset. 2026-12-08: after one lost camera image (1/3)
  the outline went on, then ended on "Robot error -2801", a lift, without the lift wording that the lift retry
  (1.40.1) waited for. Any lift code in a robot error now counts as a lift and is waited out (`MapSyncRunner.lifted`).
- User: once the camera feed is regained, the retry counter should reset to 0. A lost image with the robot 0.5 m or
  more from where the previous one stopped it now starts the count again (`CAMERA_PROGRESS_M`). A robot that does not
  get away still fails after 3 tries. Pilot only.
Version 1.40.11: the back-off along an outline follows the robot's own erase.
- User: the sync still failed because the robot was a few cm outside the safe area. 2026-12-08: the outline left
  the safe area 30 cm off the edge, and the back-off along it began. The robot switched to "auto erase" (accepted
  since 1.40.7), then backed along the path it had recorded, the stray included. The back-off stopped on its 12 cm
  sideways limit ("Back-off deviation >12 cm (17 cm)"). While recording, that limit is now 40 cm
  (`RECORDING_BACK_LATERAL_M`). Other back-offs keep 12 cm. Pilot only.
Version 1.40.12: map sync moves from inside an obstacle's reserve; the map read is retried after a restart.
- User: the sync keeps refusing to go to the start, or fails on turn errors. 2026-12-08: the robot stood within the
  tracking reserve of a saved obstacle. The first pivot of the move to the start was refused by the gateway before
  any movement ("Local obstacle inside the robot envelope"), although the sync's plan allowed it. During a map sync,
  a move now leaves out of the gateway's guard the saved obstacles whose reserve the robot already stands in
  (`NavigationRunner.syncStandingIn`, `map_sync_obstacle_released`). The camera and the bumper still stop it.
- After a restart of the robot (Service → Maintenance), the robot refused every request for its element list
  ("result 1"), for minutes, and each sync failed at once with "The robot map could not be read". Such refusals were
  never seen before the restart. The sync now reads the robot map up to 3 times, 10 s apart (`MapSyncRunner.readMap`,
  `map_sync_read_retry`), which covers a brief refusal only. Pilot only.
Version 1.40.13: a refused map read reopens the gateway's robot link.
- User: the map read again once the gateway app was restarted. After the robot restart (1.40.12), the refusals
  ("result 1") went on until the gateway's Bluetooth link to the robot was reopened. When a map sync's read fails,
  the gateway now reopens that link (`restartRobotLink`, already used for refused turns) before reading again.
  Pilot only.
Version 1.41.0: restart the robot's Wi-Fi from the app.
- User: asked for a button to restart the robot's Wi-Fi. 2026-12-08: after a restart from Service → Maintenance (1.39.5),
  the robot dropped off Wi-Fi and stayed off (its `toapp_wifi_iot_status` showed no Wi-Fi for 15+ minutes, none of its
  saved networks joined).
- Service → Maintenance → "Robot Wi-Fi": the robot's last reported Wi-Fi and cloud links (`Telemetry.wifiConnected`,
  `iotConnected`), its saved networks once asked, and "Restart the robot's Wi-Fi". The button asks for the saved list
  (`Commands.savedWifiList`, read only), then makes the robot rejoin its saved networks without a reboot
  (`Commands.reconnectWifi`, `DevNet.todev_ConfType` = `ReconnectWifi`; never Disconnect / Forget). Bluetooth driving
  is not affected, and a running activity is left alone. Pilot only.
Version 1.41.1: "Restart the robot" withdrawn: the command was a factory reset.
- User: the mower lost all its saved Wi-Fi networks after the restart button, and its map still can't be read over
  Bluetooth after a power cycle. The button (1.39.5) sent `MctlSys.todev_reset_system = 1`, believed to be a reboot.
  PyMammotion's `reset_system` sends exactly that, and documents it as a factory reset. After it, the robot dropped
  its saved Wi-Fi networks, refused its map element list ("result 1"), and no longer reported "outside the task area"
  where it had before.
- The button is removed from Service → Maintenance, and `RecoveryActions.restartRobot` refuses without sending
  anything. A true restart (PyMammotion `remote_restart`, `to_dev_remote_reset`) is not implemented. Pilot only.
Version 1.41.2: copies of the cached robot map kept where adb can read them.
- User: no recent backup holds all the current changes. The robot's map was wiped by the factory reset (1.41.1). Its
  last complete reading is only in the app's private map cache, which the next complete reading (an older backup
  restored, for instance) would overwrite. Each cached map is now copied to the app's external files
  (`map-cache-history/`) at start and before any overwrite (`MapCache.keepCopies`). Pilot and gateway.
Version 1.42.0: restore the robot map from a saved copy.
- User: no recent backup holds the latest changes; asked for the app to rebuild them. The robot's map was wiped by
  the factory reset (1.41.1), then a month-old Mammotion backup was restored.
- Sync page → "Restore from a saved copy": pick a copy kept by 1.41.2 (`map-cache-history/`). The robot map is read
  fresh (never the cached one) and compared with the copy (`MapRestore.plan`):
  - Each zone, no-go zone or passage of the copy that the robot lacks becomes a phone correction (`AddedZone` driven,
    `AddedNoGo`, `AddedPassage`). The sync list then records it by driving, like any created element.
  - Restored zones are driven on the chassis side of the saved outline (the robot's own boundary), not exactly on
    its points.
  - Older versions of changed elements (same kind, overlapping) are listed with a delete button: the robot refuses
    to start recording a zone inside its older copy (-1122).
  - Elements in the robot but not in the copy are counted, never deleted by the restore.
  - Pressing again adds nothing already in the robot or among the phone corrections.
  Pilot only.
Version 1.42.1: a new zone inside its older copy in the robot deletes that copy first.
- User: the changed area does not sync; the existing area is not deleted first, and the sync fails because the new
  one is inside the old one. 2026-12-08: a month-old backup restored brought back the robot's older copy of a zone
  the phone held as a zone to create. Its whole outline lay inside that copy, and the sync stopped at once with "no
  point outside the robot's existing zones".
- A zone to create whose start lies inside the robot's zones now looks for its older copy: a robot zone sharing at
  least half of the smaller of the two outlines (`MapSyncPlanner.olderVersion`). That copy is deleted first, as for a
  replaced zone (`map_sync_delete_older`). Elements the robot removes with it are kept on the phone and recorded
  again. Without such a copy the sync still refuses. Pilot only.
Version 1.42.2: each saved map copy listed once.
- User: the copy to restore was not offered. Nine copies of two maps were kept, and the restore listed the six newest,
  all of the restored backup. Copies with the same elements are now listed once, at their oldest save time, with their
  element counts. A copy identical to the newest one is no longer kept (`MapCache.copies`, `keepCopy`). Pilot only.
Version 1.42.3: the join onto a mower-placed edge ignores saved obstacles; restore button first.
- 2026-12-08: the join from the start point onto a mower-placed edge stopped 2 s in, "Local obstacle inside the
  robot envelope" (a saved obstacle beside the edge). The recording of such an edge already leaves the saved obstacles
  out (1.39.x); the join now does too (`recordExactly` around the join). The bumper and camera still stop the robot.
- User: the restore still only synced one area; "Add to the sync list" was below the delete buttons and was not
  pressed. It now comes first. The older versions are marked optional: the sync deletes each older zone just before
  recording its new version (1.42.1). Pilot only.
Version 1.42.4: zones re-traced on their driven edge get the ground of an exact edge.
- 2026-12-08: a zone restored from a saved copy (driven, retraced 2.5 cm inside its edge) stopped twice on "Robot
  outside the navigable area" as its recording started: with the chassis on the outline, its footprint reached past
  the zone's ground. Zones to create that were driven (`AddedZone.driven`, restored ones included) now widen the
  sync's planning ground like mower-placed edges (`MapSyncPlanner.withExactGround`). Pilot only.
- User: did not delete anything, yet 12 restored items vanished. The robot map lists single-point "passages". 13 of
  them were restored (1.42.0) and saved, could not be read back at the next start (a passage needs 2 points), and
  were dropped without a word, then the shortened list was saved. The 10 restored zones and 2 no-go zones were kept.
  The restore now takes only elements the robot can record (`MapRestore.recordable`: 3 points for a closed outline,
  2 points and 1 m for a passage). Unreadable saved corrections are now logged at start (`map_corrections_unreadable`,
  `MapCorrectionJson.lastDropped`).
Version 1.42.5: restored zones are driven like mower-placed edges.
- User: the first restored zone would not sync, "outside the safe surface". Restored zones were still checked against,
  and bent round, the saved obstacles. Their outline is the robot's own former boundary, often beside shrubs or walls
  where obstacles were saved. Restored zones (`AddedZone.restored`; earlier ones recognised by their label) are now
  checked and driven without the saved obstacles, the join and the recording included (`SyncItem.drivenEdge`), like
  mower-placed edges. The bumper and camera still stop the robot. Zones recorded by driving keep the obstacles. Pilot
  only.
Version 1.42.6: drifting off the line, the follower may steer back with the whole rotation.
- User: a restored zone along a paver edge still went wide at the end, a wheel on the lawn. The log showed the right
  line (23 cm inside the edge), followed to a median 3 cm, then the mower curving outwards for 15 s, 28 cm off it,
  with the straight-line steering bound (half the rotation, -50 of 100) held all along; a front caster that grabbed
  played a part. Beyond `DRIFT_FULL_STEER_M` (0.12 m, where the speed governor starts), a correction towards the line
  may use the whole rotation; steering away from it keeps the usual bound. Same change in the ESP32 gateway's
  `gw_follow.cpp` (test `test_follower_drifted_off_steers_back_with_the_whole_rotation`). Gateway and pilot.
- User: tapping an element of the sync list should highlight its area. It was only drawn a little thicker. The element
  tapped (while no sync drives) is now filled and outlined in blue over the others, which fade, with its driven trace
  dashed, and the map frames it (1.5 m around); tapping it again shows the whole map. Pinch and pan restart per element.
Version 1.42.7: a sync no longer drives a long straight line off the map to an outline.
- User: going to an area to sync, the mower took a short cut straight into retaining blocks. The older copy of the
  zone had just been deleted and the zone being recorded is left out of the plan, so no mapped ground led to its
  start: the way was planned 23.5 m off the map, a straight line without border check, and the robot climbed the
  blocks (lift alarms). During a sync, a way to an outline more than `SYNC_OFF_MAP_LIMIT_M` (3 m) off the mapped
  ground is now refused, asking for the mower to be driven near the start first.
- The same run then failed with "List is empty": single-point "passages" removed with the former zone were recreated
  and their trace crashed the sync after the zone was recorded. Only elements the robot can record are recreated
  (`MapRestore.recordable`).

Version 1.42.8: a corrected zone split by its former copy is deleted first.

- User: a corrected zone was driven in full twice but never saved. The robot keeps only the part of a new zone outside
  its existing zones and refuses it when that part falls into several pieces (-1130, "divided into multiple sections").
  Outside the zone's current copy and its neighbours, the new outline left a main piece and a 0.06 m² sliver. When the
  current copy would split the new outline that way, but deleting it leaves one piece
  (`MapSyncPlanner.splitUnlessDeleted`), the copy is now deleted first, as for an outline wholly inside it. The sync
  screen says so before the start. A restored zone's older copy in the robot is handled the same way.

Version 1.43.0: a synced zone keeps the points it was synced from.

- User: zones are made of points placed with the mower, more exact than the path the robot records while driving
  round them; those points should stay after the sync and be the base of every later sync. Once the robot holds a
  synced zone, the outline it was synced from is kept on the phone under the zone's new identifier
  (`PlacedOutlines`, `MapSyncPort.keepOutline`) and its former identifier is forgotten. The map shows each kept zone
  with those points, and edits and later syncs start from them. The robot's own outlines stay beside them
  (`RobotMap.mammotionShapes`), and the Mammotion map cache still saves the robot's own map.

Version 1.43.1: an old robot error no longer stops a new move.

- User: a zone could not be re-mapped, the sync stopped with error -1100 (robot outside a task area). The robot had
  accepted the recording; the error was the one it gave a minute earlier when a return to base was refused, read
  from its error history as the recording started.
- A robot error dated before the current route or map navigation started is now logged (`robot_error_stale`) without
  stopping it. Manual control, mowing and tests still stop on every error.

Version 1.43.2: a sync outline waits for a lost gateway link instead of failing.

- User: an outline recording stopped on a link error; it should be retried before failing. The gateway's Wi-Fi went
  silent for 2 s while the robot kept recording. The sync resumes an outline after a link failure, but a lost gateway
  link was not counted as one, so the outline was abandoned at once and the robot's recording cancelled when the link
  came back 3 s later.
- A lost link is now counted: the sync waits up to 20 s for it and drives the rest of the outline (up to 10 times).

Version 1.43.3: touching an obstacle in the list rings it on the map.

- User: on the Obstacles screen, touching an obstacle's text should highlight it on the map. A sync stopped on
  "Local obstacle inside the robot envelope" with nothing visible on the camera, and the list gave no quick way to
  see which marker was the one in the way.
- Touching a saved or presumed obstacle's text now draws an orange ring around its keep-out reserve, tints the row,
  and scrolls the map back into view. A presumed obstacle (not otherwise drawn on that map) is drawn while it is
  highlighted. Touching it again clears the highlight.

Version 1.43.4: the Obstacles screen's map stays at the top and zooms to the touched obstacle.

- User: the map on the Obstacles screen scrolled away with the list, and touching an obstacle's text should zoom to it.
  The map is now fixed below the title bar (`PushedPage` `pinned` slot) while the lists scroll under it. Touching an
  obstacle zooms and centres the map on it (`MapLive` `focus`), the ring at about a quarter of the map's width; touching
  it again clears the highlight and shows the whole map.

Version 1.43.5: a long sync outline gets time to finish.

- User: a zone sync stopped on "maximum duration reached" when it was close to finishing. Every move had a fixed
  10-minute limit; the 51 m outline, recorded at trace speed with many pivots, averaged 0.084 m/s and reached the
  limit 3 points from its end, so the robot's recording was abandoned.
- A recorded outline's limit now scales with its length (`NavConfig.recordingDurationMs`): length at 0.04 m/s, never
  under 10 minutes, at most 60 minutes. Other moves keep the 10-minute limit.

Version 1.43.6: a refused base entry says why in the log.

- User: no route could be prepared for any zone or route mode ("Base entry axis outside the reachable passage"). The
  log only held that sentence, so the cause could not be told apart: the reversing point in front of the base off the
  safe surface, reversing out of the base unsafe, or no link from that point to the route's start.
- The refusal now carries, for each entry direction tried, the point and which of those checks failed (with the
  link's own reason), and the preparation log adds the base approach distance, the numbers of accesses, obstacles
  and avoided areas, and the route's start. The message on screen is unchanged.

Version 1.43.7: a failed route preparation saves its inputs.

- User: no route could be prepared for any zone, first "Base entry axis outside the reachable passage", then "Empty
  free domain or target", and the calculation ran for minutes. The same robot map planned at once on a computer; the
  accesses, obstacles and avoided areas the phone adds could not be seen.
- A failed coverage or route preparation now saves the map as planned (corrections and kept outlines applied), the
  zones, start, base, accesses, obstacles, avoided areas and settings in `files/planning-dumps` (last 10), to replay it
  on a computer, and a coverage failure is logged too (`simulation_preparation`, result `PLAN_FAILED`).

Version 1.43.8: route preparation inputs are saved when it starts.

- A calculation that runs for minutes without ending left nothing to replay. The inputs are now also saved when a
  calculation starts (same `files/planning-dumps`, stage `begin`).

Version 1.43.9: routes plan on the robot's outlines again.

- User: no zone could be mowed; the route calculation stalled or failed ("Base entry axis outside the reachable
  passage", "Empty free domain or target"). Since 1.43.0 the zones synced from placed points were planned on those
  points. They stand inside the robot's recorded outline, which the planner reads as the chassis side, so each kept
  zone shrank again and neighbouring zones no longer touched; the robot's joins between zones are single points, so
  with six kept zones the base reached no zone. Replaying the phone's saved inputs: no link with the placed points,
  a link with the robot's outlines; the avoided areas made no difference.
- The map every route, drive and simulation plans on (`RobotUi.robotMap`) keeps the robot's own outlines with the
  local corrections. The placed points stay the base of edits and later syncs (`mammotionMap`, `correctedMap`).

Version 1.43.10: the joystick no longer surges and stops on a slow gateway link.

- Joystick setpoints were only written when the command queue was empty. When the gateway took 300-1200 ms per
  write, the bumper-mode and error reads kept the queue busy: no setpoint for up to 4 s, the robot stopped, then
  surged on the next one. One joystick setpoint now always waits next in line, and the reads only go out when
  nothing else is queued.
- The lift guard counted a gap in the writes as expected distance, so the stop that followed ended as "wheels
  commanded without progress". A written setpoint now counts for 800 ms at most, as the robot stops by itself after
  about a second without one.

Version 1.43.11: the gateway logs what its camera watch saw on each drive.

- A route drove into a pot and nothing showed whether the watch was armed, received frames, or saw the pot and
  scored it too low. The gateway's log now has `vision_armed` when a drive starts, `vision_window` every 20 s and
  `vision_drive` at the end: frames analysed, delay to the first frame, stops, the detections set aside (saved
  furniture, beside the route, outside the outline, plants) and the best score of each kind the watch stops for,
  weak ones included.

Version 1.43.12: joystick on a slow gateway link, and old lift errors.

- With gateway writes of 400-550 ms, the bumper-mode and error reads still took every other write slot. They now go
  out every 1.5 s instead of 0.5 s while the last write took 300 ms or more.
- The robot's error list, read as a joystick drive starts, held a lift from before the drive that had already been
  cleared on the robot; it stopped the drive with a lift pop-up. A lift dated before the drive, with the robot not
  reporting itself lifted, is now only logged (`lift_stale`), as routes already did.

Version 1.43.13: a map sync backs along the robot's own track when it has drifted off the outline.

- On loose gravel the robot drifted left off an outline being recorded and left the safe area twice at the same spot.
  The first back-off worked; on the second the outline point 0.5 m back lay beside the robot (80°) rather than behind
  it, the straight back-off was refused and the outline abandoned. The robot now backs along the positions it actually
  drove (`map_sync_back_track`), which are behind it, then carries on along the outline.

Version 1.43.14: a start refused with the chassis over the area's edge drives the robot in first.

- A weed mow stopped on "Robot envelope outside the safe corridor" with the robot 13 cm inside the edge of its
  area, its chassis out; no back-off fitted, and every start after that was refused ("Link unreachable … No safe local
  link") until the robot was moved by hand; it should be driven into the area first. The drive back inside only ran when
  the robot itself reported self-check 25.
- A start or resume refused by the planning, with the chassis over an edge away from the base, now drives the robot,
  blades stopped, to the nearest point 0.75 m inside the area (`PointPlanner.wellInside`, `route_edge_drive_in`), then
  starts again. Replayed on the saved map: the move plans a straight 0.66 m line in. A refusal by a guard does not move
  the robot.

Version 1.43.15: the home screen's "% mowed" counts the stripes mowed.

- A weed mow had covered every stripe while the home screen read 78 % mowed. That figure was the robot's position
  along its current plan, which includes the links and the way home and starts again from zero after each resume.
  The home screen now shows the share of cutting stripes mowed over the whole mowing (`cutProgress`), as the mowing
  bar already did; the plan position only for a drive without cutting.

Version 1.43.16: routes give saved obstacles room, and the map shows them over the signal heat map.

- A pole saved with no safety margin stopped a mowing four times in two minutes ("Local obstacle inside the robot
  envelope"). The links and resume joins were planned with the chassis side 2 cm from the pole, while the tracking
  guard checked them against the robot's whole turning envelope (56 cm from the pole's centre on the Yuka mini).
  Route planning now keeps at least a 12 cm margin around every obstacle (`LocalObstacle.MIN_PLANNING_MARGIN_M`, applied
  in `DockClearance.fit`), and the guard checks a move along the route past a planned obstacle against the chassis
  side plus 4 cm (`FollowObstacleGuard.passReachM`). Pivots beside it and obstacles added during the mowing keep the
  whole reserve. Replayed on the saved plan: the resume join passes 0.43 m from the pole's centre, the guard line is
  0.35 m. Stripes now end 12 cm further from an obstacle saved with a margin under 12 cm, and a mowing interrupted
  before this version cannot be resumed if such an obstacle is on its area.
- The map drew the signal heat map over the saved obstacles, hiding them; it is now drawn underneath.

Version 1.43.17: in light mode the status bar text is dark again.

- In the light theme the status bar text and icons could be white. The first `enableEdgeToEdge` call (following the
  phone's dark mode) is the style the library reapplies on every configuration change. Both calls now share one style
  whose dark mode check reads the app's theme and the intro (`MainActivity.darkSystemBars`); the navigation bar
  follows the same rule.

Version 1.43.18: the status bar text turns dark when the intro ends.

- 1.43.17 still left white status bar text in the light theme: the intro's state was only read inside the effect that
  applies the bar style, so the end of the intro never reapplied it. It is now read where the style is chosen.

Version 1.43.19: with the Sweep pattern, passes roll round a small obstacle instead of stopping at it.

- A 10 cm clothes line pole in the middle of a 6.6 × 5.6 m area stopped every pass at its turning reserve, about
  0.8 m from it. The area fell into 14 cells, too small for the racetrack order, and was planned with 55 pivots,
  only 4 cells taking rolling U-turns. With the Sweep pattern, an obstacle of at most 0.35 m (radius plus margin)
  no longer cuts the passes: each pass whose line comes within its turning reserve bends round it, with arcs of at
  least the follow radius, keeping the whole turning reserve plus 2 cm (`ObstacleBend`), so the chassis never
  reaches the margin at any heading. The pass ends, where the robot may pivot, keep the reserve too. An orientation
  where a bend does not fit (too near a pass end or another obstacle) is skipped, and the area falls back to the
  passes cut by the obstacle, as before, if none fits. Replayed on the saved plan: one main cell, 14 pivots instead
  of 55, full preparation accepted, no stop from the tracking guard along the passes.
- Oblique rolling U-turns at a slanted border need 1.5 m of pass left; after a bend only the straight end piece
  was counted. `TurnOptimizer.candidates` now also takes the whole pass lengths for that rule, the shortening still
  staying within the straight piece (unchanged for straight passes).

Version 1.43.20: the manual pass angle is set to the degree.

- The manual direction of the passes went in 5° steps (0 to 175°); real borders rarely sit on a multiple of 5°. It now
  goes in 1° steps (0 to 179°, the planner works in whole degrees): the slider for a rough angle, −1° / +1° buttons
  for the last degrees (wrapping round, 180° being 0°), and a finger drawn along a border on the guide map reads to
  the degree.

Version 1.43.21: the screens show the zones with the points placed with the mower.

- Since 1.43.9 the screens drew the robot's own recorded outlines, the map the routes plan on. They now draw the zones
  with the points placed with the mower and the local corrections, the same map as the editor (`RobotUi.shownMap`):
  the main map (drawing, framing, zone names, zone choice by touch), the route preview, the driven recording and the
  service and test pages. Display only: routes, drives and simulations keep planning on the robot's outlines
  (`RobotUi.robotMap`), so the passes of a route may stop short of a drawn border by the difference.

Version 1.43.22: Sweep passes bend round a small obstacle as close as the chassis allows.

- User: a 41 cm wide mower should not keep 0.7 m from a 10 cm pole when it drives past it. Since 1.43.19 the bends
  kept the whole turning reserve (corners of a pivot on the spot, 0.46 m for the Yuka mini) round the obstacle's
  margin. The bend radius is now the smallest, by centimetres from half the width + 5 cm beyond the margin, where the
  chassis outline of the planner keeps 2 cm from the margin all along the bend (the front corners swing out while
  turning). The pass ends, where the robot may pivot, still keep the whole turning reserve.
- Replay of an area with a 10 cm pole (22 cm with the planning margin): passes 0.49 m from its centre instead of
  0.70 m, 6 pivots instead of 14, preparation accepted, no stop from the tracking guard.

Version 1.43.23: maps and obstacle screens show the gap the routes really keep.

- User: a 10 cm pole looked far larger on the mowing preview. The dashed circle round each obstacle was the turning
  reserve of a pivot on the spot (1.1 m across for a 10 cm pole with no margin), and the obstacle screens gave it as
  the "avoided area" (0.56 m). The light fill is now the margin the route planning really keeps (at least 12 cm,
  `LocalObstacle.planningMarginM`) and the dashed circle the edge the mower's side stays outside when it drives past
  (5 cm further). The obstacle screens show "Gap kept": the side gap when driving past, the robot centre's distance
  then, and the distance kept where it may pivot.

Version 1.43.24: the factory reset is gone from the code, and a collision lock refuses the joystick again on robots
whose bumper reads "alert" at rest.

- The `todev_reset_system` command (a factory reset that erased the robot's Wi-Fi networks on 2026-12-08, withdrawn
  from the screens in 1.41.1) is no longer built anywhere: its builder, the dead restart code behind it and the hidden
  restart button are removed. `FactoryResetGuardTest` keeps it out of the sources.
- Since 1.32.5 the joystick ignored self-check 25 with the bumper reading clear (25 is also "outside the task area").
  On a robot whose bumper reads "alert" at rest, the app masks that resting value, so the bumper always read clear and
  a real collision lock, even right after contact code 1014, no longer refused the joystick. The joystick now ignores
  25 only when the raw bumper bits read clear too. Robots without a resting alert are unchanged (no resting value was
  ever learnt on the robot used here).
- Tests that always failed, fixed without changing the app: the edge-contact messages are checked with French numbers
  whatever the computer's locale, and the reconnect Wi-Fi, saved Wi-Fi list and reset charging station commands are
  checked byte for byte per robot model.

Version 1.43.25: code clean-up, no change in behaviour.

- Names written with their full package in the code (95 of the project's, 47 of libraries) are imported instead; 3
  library names stay written in full where the short name means something else in the file (Compose `Color`, a local
  `delay`). Checked by compiling before and after: every class gives the same instructions and calls, only the
  source line positions differ (Compose source information, line numbers passed to calls).
- The 8 non-null assertions (`!!`) are replaced with null-safe code; each value was already known not to be null
  where it was asserted (a filter, a recordable element, a heading known whenever the robot cannot pivot).
- Code guardrails: inline project names and non-null assertions pass again, the inline library name baseline goes
  from 17 to 15. Still over: the file and function size limits.

Version 1.43.26: Sweep bends round a small obstacle leave room for the robot's drift.

- User: the mowing of an area failed at its clothes line pole. The 1.43.22 bend planned the chassis 5 cm from the
  pole's planning margin (passes 0.49 m from its centre). On the robot the bend drifted 17 cm towards the pole (0.43 m
  from its centre), the chassis outline entered the margin and the gateway stopped the mowing ("Robot envelope outside
  the safe corridor"); the back-off and the link back to the route then stopped again next to the pole ("Local
  obstacle inside the robot envelope", back-off blocked) and the mowing was interrupted. The same run drifted up to
  15 cm on curves and 26 cm on U-turns.
- The bends now keep the chassis 20 cm from the margin all along (`LocalObstacle.PASS_SIDE_GAP_M`), still sized on the
  chassis outline. Replay of that area: passes 0.64 m from the pole's centre, preparation accepted, no stop from the
  tracking guard. The maps and obstacle screens show this gap.

Version 1.43.27: a wheel stalled against something during the mowing backs off and goes on.

- User: during a turn next to retaining blocks the robot got stuck and did not back off. It stopped moving, then
  raised -395 (right wheel hub motor phase overcurrent). That error stopped and interrupted the mowing at once,
  without any back-off; the resume pushed from the same spot and raised -395 again within 10 s; driven 25 cm back
  with the joystick, the next resume went on.
- During gateway tracking, a wheel stalled, overloaded or over current (`WheelStall`) now stops the tracking and is
  recovered like a turn refused by the robot: straight back-off checked against the map behind the robot, then a
  gentle restart; a second one at the same spot stops the mowing as stuck. Wheel motor hardware faults (Hall sensor,
  phase loss, voltage, temperature) still stop at once, and so does a stall outside gateway tracking or one the
  tracking does not take over within 3 s.

Version 1.43.28: no pass turns next to a Wall edge.

- User: the robot got stuck turning next to retaining blocks along one side of an area. The planner lets the chassis
  overhang a recorded outline by up to 15 cm in a manoeuvre; the pass ends there were 0.40 m from the outline, so the
  pivot swung the front corners over it into the blocks and the right wheel stalled (-395). The Wall border type only
  moved the border lap away from the edge, not the turns.
- Along a portion marked Wall, the pass turns no longer swing the chassis over the edge: pass ends keep a whole pivot
  radius from a 10 cm band along it (about 0.58 m from the edge for the Yuka mini) and the U-turns are checked against
  that band (`CoveragePlanner.WALL_BAND_M`). The border lap along the wall is unchanged: it drives along the wall
  without turning. Mark the blocks side as Wall in the border types for this to apply.

Version 1.44.1: gateway too hot or too cold alert on the pilot.

- User: the gateway phone left in a freezer reached 1 °C with no warning. The pilot (through a gateway) now notifies
  when the gateway battery is at 5 °C or below (critical at 0 °C or below) or at 45 °C or above (critical at 50 °C,
  or Android's thermal status severe/critical), with 2 °C of hysteresis (`GatewayAlertPolicy.temperature`).
- Temperatures at or below 0 °C were shown as "—"; only an unreported temperature is now. The health card shows a
  cold battery in the warning colour and lists it among the gateway warnings.

Version 1.44.2: caster transits keep off the edges; stale robot errors no longer fail a gateway leg.

- User: transits still ran too close to the boundary edges and the front casters took the robot over them far too
  easily; a few extra metres are fine. A replay of the planned mission showed the base ↔ area transits with the
  chassis side 0 to 16 cm from the outline over about 27 m each way where much more room was available: through narrow
  parts the transit fell back to the shortest path, which hugs one side. For a robot with front casters, each transit
  is now also routed on a grid weighted by its clearance from the outline (`ClearanceRoutes`: a metre against the edge
  costs up to five metres in the open, DANGER and WALL bands cost more) and kept when it is clearly clearer for at most
  1.5 × the length + 6 m. On the replayed plan: about 7 m less along the edges each way for about 9 m more; the centre
  stays 0.6 to 1.7 m from the edges wherever the room allows, and goes down the middle of narrow strips.
- A robot error read late from the robot's history and dated before the gateway's leg started no longer fails that
  leg (the pilot already ignored it): a platform service core dump (-8000032) re-read 61 s later had failed the resumed
  leg and left the mowing interrupted.

Version 1.44.3: every area can be renamed in the app; a remapped area keeps its app name.

- User: allow every area to be renamed in the app whatever its source; when an area is remapped, the new one should
  take its name from the app. The robot only lets an app read its area names (no command sets one), so the names are
  kept on the phone (`AreaNames`, `area-names.json`) and shown and used in place of the robot's. Map → Local
  corrections → Area names lists every area (robot, driven, drawn) with a Rename button.
- Every area of a complete map is remembered with its outline; a new area whose outline overlaps one that has
  disappeared (intersection over union at least 0.5: re-recorded in the Mammotion app, or replaced by the sync) takes
  its name and keeps it as an app name. Areas never renamed in the app follow the robot's name.

Version 1.44.4: phone changes can be discarded from the sync page.

- User: a passage that will not sync and a no-go zone stayed on the sync page, and deleting the no-go zone did not
  work. Both existed only on the phone (a passage kept when the robot removed it with a replaced zone, and a no-go
  zone drawn as an obstacle), while "Delete from the robot" lists only the robot's elements. Each difference now has a
  Discard action (with a confirmation) that removes the phone changes behind it (`MapSyncPlanner.discarded`): a
  phone-only element disappears, a changed robot element goes back to the robot's version. The robot is not touched.

Version 1.44.5: a re-synced area keeps its app name.

- User: how is an area handled when it is replaced by a re-sync after changes? It was not: the sync records the new
  area and reads the map while the former one still exists, so the new one was remembered under the robot's name and
  had nothing to take over once the former one was deleted (the delete-first variant lost it the same way through the
  phone copy). The sync now passes the name straight to the area it recorded (`AreaNames.transfer`), and an area that
  appeared while an overlapping one still existed takes that one's name once it has gone (also when an area is
  re-recorded in the Mammotion app before the old one is deleted).

- 1.44.6: the automatic direction keeps the direction with the fewest pass turns. Replaying the areas showed the planner
  did pick it, then swapped it for the length-ranked 15° reference because it left 0.2 to 1 point more of the area
  uncut than that reference (0.2 point allowed); in one area 41 passes became 67. A plan with fewer pass turns than the
  reference may now cover up to 1.5 points less (`TurnPreference`), and when neither reaches the coverage asked, the
  one with fewer turns is kept if it mows nearly as much.

- 1.44.7: a trajectory exit that leaves the robot beyond its task area no longer ends the mowing. The gateway stopped a
  leg with the chassis over the edge and the robot raised self-check 25 a second later; the stop confirmation failed on
  it ("Robot protection active") although Resume then drove the robot back inside at once. The lock is now accepted
  through the stop and, with the robot beyond its area, the route stops with a passing fault (`TransientResume`): the
  automatic resume drives it back inside with blades OFF and resumes from the saved progress, report and alert held.

- 1.44.8: "nearest the mower" enters the area at the closest point the mower can drive to. From the base, the lower
  bound used to skip far entries could not be computed (infinite) and dropped every entry but the first one, the nearest
  in a straight line: an area was entered at its far end after 51 m of driving instead of 41 m at its other end. An
  uncomputed bound no longer prunes, and the first entry is ranked by its link cost (driving distance and time, turns
  included) rather than its length alone. Also: the automatic resumes (rain, passing fault, dock, lift) prepare the route
  again on the current map, as Resume does, when the map changed since the stop (station observed again on re-docking);
  the rain resume was refused with "The route must use the connected robot's map".

- 1.44.9: the mower slows down towards a rolling turn instead of reaching it at full speed. The curve speed limit only
  saw the bend within 0.5 m of it, where braking from a pass at 0.48 m/s to the U-turn's ≈ 0.15 m/s needs about 0.4 m
  plus the ≈ 1 s position and heading delay: the mower ran past the start of the turn, came off the line and was
  stopped outside its corridor (5 of the 6 corridor stops of a mowing, all just before a U-turn). Each bend within
  braking distance now sets the speed reached 0.2 m before it, at the usual 0.25 m/s² deceleration (≈ 0.2 s more per
  U-turn). Same change in the ESP32 gateway follower, parity vectors updated on both sides.

- 1.44.10: the mower turns uphill on slopes, more on steeper ones, from the start of each pass. The slope trim of a
  straight line started from zero at every pass, built up over metres and stopped at 12°: short passes across the slope
  by a footpath drifted downhill onto the outline. Now, on the gateway, each line starts from the slope expected from
  the tilt of the gateway phone on the robot (mount and flat-ground reference sent by the pilot with the leg; the slip
  per degree of slope, and an unknown mount, fitted to what the passes measure), otherwise from the slip remembered at
  that place; within the line, the slip it measures itself (sideways movement its heading does not explain, once
  settled on the line, beyond 4 %) takes over. Trim limit 25°. Same per-line measurement and limit in the ESP32 gateway.

- 1.44.11: the route preview shows the charge the mowing needs, in % of one full battery (150 % = one full charge and
  half of another), instead of a recharge count ("≈ 1" said nothing about how much charging). From the full route
  simulation, every battery drop summed, or from the distance and the configured autonomy.

- 1.44.12: the route preview really shows the charge needed. 1.44.11 added it to the route simulation and the distance
  estimate, but the preview takes its estimate from the forecast calibrated on past mowings, which rebuilt it without
  the charge: the preview still read "≈ 0 recharge(s)". Charge from the calibrated driving time and autonomy.

- 1.44.13: the gateway camera no longer stops the mower for a "fire hydrant". A route crossing the carport stopped on
  one (76 %), found no way round the obstacle it placed in the narrow passage and put the rest of that stretch off.
  Hydrants here are in the ground: the label can only be something else, and the bumper still stops on anything real.

- 1.44.14: a pivot that keeps overshooting no longer hunts on the spot. On the sloping lawn by the raised gutter the
  mower pivoted back and forth for 35 s, every pivot 60–90° past its target with the heading reported once a second.
  Each reversal now halves the pivot speed and widens its end by 8°; after three, the mower drives forward while
  steering for 30 cm before it may pivot again. Same in the ESP32 gateway follower.

- 1.44.15: the mower slows progressively towards rolling turns. A mowing on 1.44.12 held 0.35–0.45 m/s until 3 s
  before each U-turn, then dropped to 0.16 and 0.12 m/s in the last two seconds (braking at 0.25 m/s², about 0.4 m).
  Braking ahead of rolling turns and bends is now 0.12 m/s²: it starts about a metre (3 s) before the turn. Sharp
  pivot corners keep their braking (the vertex is reached precisely). Same in the ESP32 gateway follower.

- 1.45.1: a camera obstacle that would cost most of the mowing now stops it instead of sending the mower home. Under
  the carport the camera saw a "car" (76 %) with nothing there; no way round fitted the narrow passage, so the repaired
  route left out all 669 m of cutting still to do and drove the 28 m back to the dock. When a repair around an object
  only the camera saw would leave out at least 10 m and half of the cutting still to do, the mowing stops with its
  progress kept: check the spot, then resume. After a camera pause (lost image or object ahead) the mower also resumes
  from where it stopped, without the 30 cm back-off it makes after leaving its line.

- 1.45.2: the gateway camera no longer stops the mower for a vehicle standing beyond the map. The route crossing the
  carport beside the parked car stopped on a "car" (76 %) the camera placed 30 cm inside the area's border; the car
  stands just beyond it, and the route cannot reach it without leaving the map, which the tracking already stops. The
  pilot now gives the gateway the map's zones and passages; a car, truck or bus placed beyond them, or less than 40 cm
  inside a border (the camera's distance error close up), is ignored. People, animals and other objects still stop it.
  Also in 1.45.2: the map correction editor zooms in up to 100× (20× before) to place points to a few centimetres;
  its points and lines keep their size on screen. The other maps keep 20×.

- 1.45.3: a zone extended on the phone can be synced again. A zone grown with mower-placed points was refused with
  "The robot cannot drive this outline: Route outside the safe surface": the drive check planned on the robot's own
  recorded outlines with the corrections applied to them, while the outline to record follows the mower-placed points
  shown on screen, so the new edge fell outside that ground. The sync's checks, and the corridor watched while it
  records, now also count every zone corrected on the phone, as it is shown, as ground the robot may drive on.

- 1.45.4: the gateway's health on the Service screen (under the robot card) is shown on two lines: battery and Wi-Fi,
  then rate and temperature, in equal columns. The four side by side did not fit on one line; a value too long for its
  column now ends with "…" instead of being cut.
- 1.45.5: zones can be merged for good. In the map correction editor, a selected zone has a new "Merge" tab listing
  the zones within 60 cm of it. Pick one and the preview shows the joined outline. It keeps the selected zone's name and
  fills the gap only where the two zones face each other. The merge is a correction like the others (list, disable,
  delete). Before recording the joined outline, the sync deletes the merged zone from the robot and checks that it is
  gone; passages and no-go zones the robot drops with it are recorded again. The merged zone's outline is kept on the
  phone, so an interrupted sync can be resumed.
  Also in 1.45.5: the flat-ground tilt reference accepts the gateway phone lying face down (screen to the ground, for a
  prism in front of its cameras). Before, it refused it as "upside down". A face-down reading is turned back over about
  the phone's long axis, so the top of the phone keeps pointing the same way and the mount angle keeps its meaning.
  Steep face-up holders (up to 135°) are levelled as before.
- 1.45.6: the sync page no longer warns "outline too long for one drive at this speed" on a long zone (for example
  several zones merged). The warning still checked the old fixed 9-minute drive. Since 1.43.5 a recorded outline's time
  limit has grown with its length, up to an hour. The warning now appears only past what one recording can drive
  (144 m) and suggests splitting the zone.
- 1.45.7: in the light theme, the status and navigation bars no longer turn blank white when a full-screen page opens
  (sync, map corrections, border types, task detail, other full-screen pages and dialogs). Each of these opens in its
  own window, which kept white bar icons over its white background. The icons now follow the app's theme in every
  window, as 1.43.17/1.43.18 did for the main screen.
- 1.45.8: camera stop photos are kept on the pilot. When the gateway's camera watch stops the robot, it draws what it
  saw (red box, label, score) on the frame it stopped on and sends that frame to the pilot. The pilot keeps the last
  200 in its app folder (`vision-stops`, readable over adb). A new "Camera stop photos" entry under the gateway's health
  on the Service screen lists them by time, with label, score and robot position; tap one to view it full width or to
  delete it. Before, the frame stayed only inside the gateway app, where it could not be checked.
- 1.45.9: the map sync respects edges marked as a wall or a danger. A zone whose edge was placed with the mower is
  traced on its points, which are the mower's centre, so its side reached half a width past them. Along a wall-marked
  edge it went into the retaining blocks. Along such an edge the centre is now kept half a width plus 5 cm inside, so
  the zone ends there, and the sync screen says over how many metres. If keeping clear would cut the zone in two, the
  sync refuses with a reason.
  Also in 1.45.9: merging two zones no longer fills the gap where an edge marked as a wall or danger lies between
  them. Before, the merge joined two zones across the gap where retaining blocks stand. A merge that can only join
  across a wall is refused and says why.
- 1.45.10: an old robot error no longer stops a joystick drive as soon as it starts. The error list read as the drive
  starts held the -1100 ("out of a task area") from a return to base the robot had refused 14 s earlier, and it stopped
  the drive with "Control stopped: robot error -1100". Errors dated before the drive started are now logged and ignored,
  as lifts already were. A -1100 never stops the joystick, since driving back onto the map is the way out. Bumper
  contacts still always stop it.
- 1.45.11: the sync's 1.45.9 wall clearance is withdrawn. On a zone placed with the mower, the points are where the
  mower's centre already fitted with its side clear of the wall, so keeping it another half width plus 5 cm inside
  counted the gap twice, and a zone placed 5 cm from the wall was refused as too narrow. Mower-placed edges are traced
  on their points again. 1.45.9's merge change stays: a merge does not fill the gap across an edge marked as a wall.
- 1.45.12: a camera stop on an object now asks before doing anything. During a mowing or a map sync, the robot pauses
  and a notification shows the frame with what was seen boxed in red, with "Ignore" and "Keep stopped" buttons; the
  app shows the same question.
  - Ignore: the task resumes where the robot stands, without going round. The gateway no longer stops for that kind
    of object within 3 m of there for the rest of the task, and an obstacle the camera had just saved from it is
    removed.
  - Keep stopped: the mowing ends with its progress kept, or the outline is abandoned.
  - No answer within 2 minutes: the task carries on as before (bypass or pause for a mowing, failed outline for a
    sync).
  A lost image still pauses and resumes on its own, without a question.
- 1.45.13: a map sync no longer starts recording a zone where its outline comes back close to itself. The robot closes
  a zone by itself when it passes near the start of the recording again, so such a start saved a merged back area
  without its arm out to the base; no route could then leave the base ("No complete reachable order"). Starts within
  1 m of another part of the outline are now used only when no other start remains. A zone the robot saves noticeably
  smaller than its placed points (over 1 m², or 5 %) is now reported, and the phone shows the zone as the robot holds it
  instead of the placed points, so the missing part is visible.
- 1.45.14: Map → "Draw a manual access" opens the existing access drawing, which nothing in the app could reach: tap
  the points of a clear passage on the map (from the base into a zone, or between zones) and validate. Routes may use it
  with the blades stopped. "Delete the manual accesses" removes them. A short access from the base's approach point
  into the neighbouring zone lets the front areas plan again while the merged back area is missing its arm to the base.
- 1.45.15: difficulty markers (wheel slip, lift, blockage, no progress, deviation, border contact) can now be tapped on
  the map while the Difficulties layer is shown, including the heat around them. Their sheet shows what was recorded
  and when, and Dismiss takes them off the map and out of the areas routes avoid. Before, only bumper contacts, presumed
  obstacles and saved obstacles opened with a tap.
- 1.45.16: the map sync page lists zones the robot saved smaller than their placed points (the hatched part of the
  map, which routes cannot use), with "Split off the missing part". Each missing part becomes a new zone in the sync
  list, overlapping the robot's zone by 0.4 m so the two stay joined, and is driven on its points; the original zone then
  shows what the robot really holds. A sync that saves a zone short now keeps the placed points so the split is offered.
- 1.45.17: "Split off the missing part" now splits along the user's own waypoints only. The missing part is the
  placed points lying outside the robot's zone plus the placed point on each side, closed by a straight line between
  those two; the zone keeps its other placed points and shares that line. Neither shape takes any point from the
  robot's recorded trace. In 1.45.16 the split swapped the merged back area's placed waypoints for the robot's
  72-point trace, and the split-off part followed that trace too. When a straight line between two placed points would
  leave the zone, no split is offered, with a note saying why.
- 1.45.18: routes now plan on the waypoint outlines where a zone has them, widened by half the mower's width (the
  waypoints are where the mower's centre went, a robot outline is the chassis side), instead of the robot's wobbly
  recorded outline. Raw waypoints are still never planned on: in 1.43.0 that shrank every zone and no zone reached the
  base. A zone the robot saved smaller than its waypoints keeps the robot's outline for routes until it is synced, since
  its waypoints cover ground outside the robot's task area. Planning dumps now include the waypoint outlines.
  The app also keeps a read-only copy of its map state (waypoint outlines, corrections, area names, obstacles,
  difficulties, border types, zone orientations, mowing history) in `files/state` of its external folder, refreshed
  every 30 s, so it can be read with adb. Nothing is read back from it and no credentials are copied.
- 1.45.19: "Restore from a saved copy" restores a zone on the user's waypoint outline when the phone still keeps one
  for that zone, driven on its points, instead of the robot's recorded outline from the copy. Zones without waypoints
  are restored on the copy's outline as before.
- 1.45.20: a robot error that only reports poor or lost positioning (-1300 and the like) no longer stops joystick
  driving: it is shown in the status line and logged, and the joystick stays active, since driving by hand is how the
  robot is taken back under open sky. Routes, navigation tests and syncs still stop on it. Telemetry now logs the
  charging state, so a charging (docked) robot can be recognised from the logs.
- 1.45.21: an error read from the robot's error history more than a minute after it happened no longer stops joystick
  driving or raises an alert; it is logged as stale. A poor-positioning error from 18 minutes earlier had stopped the
  joystick.
- 1.45.22: a supervised drive (map sync outline, navigation) no longer ends as "Presumed blockage" when the robot
  stopped because motion commands were held up on the gateway link for over a second: the 3 s blockage window starts
  again once commands flow. A link that stays stuck still ends the drive after 15 s without progress.
- 1.45.23: a map sync paused by a link failure (gateway lost, GATT write error) keeps waiting while the link is still
  recovering: each new failure during the wait (a reconnection that drops again) starts the 20 s wait over, up to 60 s
  in all, instead of abandoning the outline 20 s after the first failure. A GATT write error had ended an outline 2 s
  before the link came back.
- 1.45.24: the "Sync with the Mammotion app" menu entry counts only changes a sync can write to the robot. Short joins
  between zones kept on the phone when a zone was replaced (under 1 m, which the robot cannot record) are no longer
  counted, so it no longer says "3 to review" while the sync page has nothing to sync.
- 1.45.25: field fixes after a backyard mow.
  - Sweep rolling joins (from the base to the first pass, and between passes) keep the same distance from walls as
    planned transits, or at least no closer than their ends already are. A rolling join had cut straight past the end
    of a wall-marked retaining wall and the robot hit it.
  - Notifications wait until the app's own retries are finished (mowing recovery, automatic resume, link
    reconnection) and are dropped if the incident clears by itself. Only alerts no retry can clear (phone fallen off,
    critical battery, failed return, rain, blade wear) are posted at once.
  - A map reloaded from the local cache after a short link drop is no longer taken for a changed map: maps are compared
    by their elements and station, not their label, so the automatic resume uses the route already prepared instead of
    re-planning and refusing it.
  - When a back-off spins without moving (sand), the robot drives forward turning towards the inside of its area until
    the chassis is back on the safe surface, then the recovery is planned again from there.
  - The gateway decodes only the camera it shows. Decoding every published camera backed up the decoder and the
    obstacle watch stopped the mower for "No camera image for 4 s" about once a minute.
- 1.46.1: mower kept leaving its area by the fence on the footpath slope.
  - Slope compensation: when the robot ends up off its line on the side the expected slip (phone tilt or remembered
    slope) is steering it towards, that expectation is dropped for the rest of the line, and for the rest of the leg
    after two such lines. A wrong-signed expectation had held the mower downhill towards a fence on three passes in a
    row until it left its area.
  - A second trajectory exit beyond the task area at the same place in one mowing, across automatic resumes, defers
    that stretch to the end of the mowing (given up if it fails again there) instead of driving down the same pass
    over the edge again.
  - The robot's out-of-area protection raised during a recovery back-off is handled as a passing fault: the robot is
    driven back inside and the mowing resumes, instead of the mowing ending with a critical alert.
  - The "move beyond the mapped zones" warning is held like the other alerts, so the automatic drive back inside no
    longer raises it. Every posted notification is now logged in the diagnostics.
- 1.46.2: resume refused with "Map changed" after an app restart.
  - On connecting, the robot's model (and so its size) is applied before the map is rebuilt. The planning map widens
    zones kept from placed points by half the robot's width; after a restart it was built for the default LUBA 2,
    the zones came out 5 cm wider than when the mowing started, and the resume was refused although the map had not
    changed.
- 1.46.3: slope handling survives gateway restarts and can be diagnosed.
  - The gateway keeps the slip it remembers by place and the phone tilt model fitted to the slips in a file, restored
    when it starts and saved after each leg. Both lived only in memory, so every restart or install of the gateway
    sent the mower back to sloped ground knowing nothing about it.
  - A failed pass's report from the gateway now includes the slope state: where the expected slip came from (phone
    tilt, remembered place or none), its value, whether it was dropped, the pass's own measurement, the uphill trim,
    the commanded speed and turn, and the phone's tilt reading.
  - A mowing started with the gateway phone's mount not set in the terrain settings notes it on the route status and
    in the log (no notification): the tilt is then only used once a few passes have taught it.
- 1.46.4: fewer notifications for problems the app gets past by itself.
  - A trajectory exit that leaves the robot with its chassis over the edge of its area (bumper and lift clear) is now
    resumed automatically, like a passing fault: the robot is driven back inside and the mowing goes on. Recoveries
    refused there ("Back-off impossible", "Robot protection active") used to end the mowing with a critical
    notification, though Resume then carried on at once. A second such exit at the same place defers that stretch to
    the end of the mowing.
  - Gateway, Bluetooth and offline notifications are held while the link reconnects even when nothing is running, and
    dropped once it is back (a gateway restart had posted "Gateway disconnected" for a 2 s gap).
  - The robot's refusal of its own return to base (-1101, no channel between the charging area and a task area) is
    logged and shown on the status line only: the app drives the return itself, and a failed return keeps its alert.
- 1.46.5: small areas with Wall sides plan again without a border lap.
  - Mowing passes keep a whole pivot radius from a side marked Wall, so the strip along it is never mowed when no border
    lap runs, but the coverage check still counted it as missed grass: two small areas were refused with "Residual area
    1.6 m²" and "1.8 m²". That strip is now left out of the coverage target, like the ring around a point obstacle. With
    a border lap it is still counted, since the lap mows it.
- 1.46.6: the automatic direction also weighs sections and separate areas.
  - Lines and Sweep with the Automatic direction: the chosen direction is also tried with the area split into sections,
    the bands that save U-turns turned to their own direction (as Optimized does), and kept when it costs less: long
    stretches rather than many short passes in the arms of an L-shaped area. The whole mission is then checked as before,
    and falls back to one direction if the sections leave too much grass at their joins.
  - Selected areas that touch, which are planned as one block, are also planned apart, each in its own direction; the
    cheaper mission is kept (robot-measured turn time included), if it mows as much grass within 0.2 point, or within
    1.5 points with fewer pass turns. Replayed on two small back areas selected together: 71 U-turns instead of 84,
    about 14 % less work.
  - A manual or "change every session" direction is unchanged.
- 1.46.7: touching areas planned apart mow the strip along their shared edge.
  - Planned apart, each area stopped its passes a pivot radius short of the shared edge, from both sides, so about a
    metre along it stayed uncut and the plan with each area in its own direction was refused for coverage. Two small
    back areas selected together were mowed across both at one direction instead of each along its length. Planned
    apart, each area's passes now run over the shared edge by that pivot radius, into the neighbour only (transits
    keep the recorded outlines). Replayed: each area along its own length, 64 U-turns instead of 68.
- 1.46.8: the map no longer overloads the phone while the robot mows.
  - While mowing with the view following the robot, the pilot app used about 340 % CPU, mostly drawing the map, with
    frames of up to a second, an "app not responding" dialog, and Android killing other apps for memory. Every frame
    of the robot's glide between positions moved the followed view, and the route comet and robot halo animated
    continuously, so the whole map (lawn, planned route, mowed trace) was drawn again many times a second.
  - While a mowing runs, these map effects pause: the robot and the followed view move at each position report, the
    comet and halo stop, and the map is drawn again only when something changes. They return when the mowing ends.
- 1.48.1: the camera question offers "Go round" instead of "Keep stopped".
  - When the gateway camera stops a mowing or a map sync for an object, the pilot still asks first with the frame,
    since many detections are false. The answers are now "Ignore" (drive on) and "Go round": the mowing goes round the
    object where it can be placed on the map, and otherwise pauses and resumes (a person or animal is waited for). A
    map sync plans the outline again round furniture. "Keep stopped" ended the task; the app's STOP still does.
    No answer in 2 minutes still goes round.
  - The gateway's switch reads "Avoid obstacles the camera sees", and its note says what is gone round and what pauses.
- 1.48.2: no lost-gateway notifications when the gateway phone restarts by design.
  - The gateway tells the pilot just before it goes away and will come back by itself: the phone shutting down or
    restarting, or an update about to be installed from a computer (`adb shell am broadcast -n
    fr.luba.poc/.gateway.GatewayRestartReceiver -a fr.luba.poc.GATEWAY_RESTARTING`, adb shell only).
  - The pilot then keeps reconnecting for up to 3 minutes instead of giving up after 5 attempts (about 45 s), and holds
    "Gateway disconnected", "Prolonged BLE loss" and "Robot offline" until then. They are posted only if the gateway is
    still not back. Before, a restart that took longer than 45 s posted all three.
- 1.48.3: the followed robot sits midway between the camera view and the mowing panel.
  - With "Follow the robot" on, the map centred the robot between fixed margins (the header and a set height at the
    bottom), so with the live camera open it sat just under the video, high in the gap above the mowing panel. The
    follow now measures the camera thumbnail (when it is in the upper half of the map) and the top of the bottom panels
    as they are laid out, and centres the robot in the map left visible between them. The map's own framing and zoom
    are unchanged.
- 1.48.4: Steep cross slopes: the mower kept drifting into a fence on a slope. On that slope the robot yaws downhill
    harder than its heading loop holds, so the slip it measures stays small and the uphill trim of each pass was built up
    again from zero (about 2.5° per metre) on every pass; one pass reached the fence before the trim was enough. The trim
    each straight line ends with is now remembered by place with the slope memory (kept across gateway restarts), and the
    next pass there starts from it (at most 15°, taken back if it pushes the robot uphill). Also fixed: on a straight
    line the pivot check compared the heading with the line itself rather than the line as held uphill, so a trim of
    20° or more read as being off the line and the robot pivoted back mid-pass and slid downhill (the 25° trim limit
    could never hold); mirrored in the ESP32 follower.
- 1.48.5: Planning speed check over adb (`diagnostics/PlanningBenchReceiver`, `DUMP` permission, read only): times the
    demonstration map's navigation on any phone and, where a mowing is saved, re-preparing it with a fingerprint check.
    First step of running the mowing on the gateway: can the gateway phone plan it again fast enough?
- 1.48.6: A return to the dock was planned down the middle of a carport where a car was parked, outside the robot's
    own zone; the robot's off-map protection stopped it there. The robot had recorded that zone as a U round the
    carport; its points placed in the app doubled back on themselves and widening them filled the U. Routes still plan
    on the placed outlines widened to the chassis side, now cut to the robot's own outline: never on ground the robot
    will not drive on (the robot's outline as it is when the cut keeps under 80 % of it or leaves holes).
- 1.48.7: Map sync and small zones: the Mammotion map does not accept zones of about 5 m². The area a zone should
    have once recorded (its outline, or the outline the robot drives widened to the chassis side when smaller) is now
    checked before the sync: under 5 m² the zone is refused with the reason (enlarge it or merge it with a neighbour);
    under 5.5 m² the Start button first shows a warning that the sync may fail, with "Go anyway" or "Cancel". Zones
    only: no-go zones are not checked.
- 1.48.8: A plan short of the coverage asked is no longer refused. A zone mowed at a chosen angle was refused for its
    residual area (`PARTIAL_COVERAGE`: published as a simulation-only preview, Start refused). Such a plan has passed the
    envelope and tool checks, which come before coverage, so it now runs; the area it leaves unmowed is still reported,
    and the "not validated at this angle, use Automatic" advice is kept for the other failures only.
- 1.48.9 (withdrawn before install): forward-arc turns on the blades-off ranges too, so that the link of a pivot
    U-turn would not spin on the spot. In the bench the dock-exit transit's arc put the chassis out of its safe corridor
    before the no-room check could pivot, and a pivot U-turn link is only planned where a rolling turn does not fit inside
    the zone. Reverted; fewer pivots is to be found in the planning, which knows the boundary.
- 1.48.10: Kotlin 2.5 compiler warnings cleared. Bare `runCatching { … }` calls whose result was dropped (103: best-effort
    cleanup, logging, optional hardware) now call `quietly { … }`, which says so and catches the same; other dropped
    results are marked `val _ =`; side-effect `zipWithNext` loops became `for` loops; redundant safe calls and always-true
    conditions removed. No behaviour change. The placed-outline robot UI test now expects the 1.48.6 clipping.
- 1.48.11: Return lanes compared by the clearance-weighted cost. The anti-rut return lanes ([ReturnLanes]) were ranked
    by plain length, and a lane 4 m shorter because it ran 1 cm from the outline of a 1.2 m wide strip won over the direct
    return, which the caster robot's clearance routing plans through the strip's middle. At return speed the robot drifted
    13 cm, left the safe corridor twice and ended outside its task area. Lanes now compare by
    `TrajectoryPlanner.transitCost` (length × the clearance weight of `ClearanceRoutes`; plain length for a robot without
    front casters); the log line gains `weightedExtraM`. A replay of the incident's planning dump picks a return 23 cm or
    more from the outline whatever the lane history.
- 1.48.12: Last Kotlin compiler warnings outside Compose cleared: the gateway's lock objects are `Any()` instead of
    `java.lang.Object()`; the leg start opts in to `CoroutineStart.ATOMIC` (delicate API, needed: a stop sent before the
    tracking thread takes over must not cancel the body that frees the slot); the wireless-debugging keeper keeps the
    deprecated `allNetworks`, suppressed with its reason (Wi-Fi must count even when it is not the default network). No
    behaviour change.
- 1.48.13: Sweep without pivots. A Sweep mowing still pivoted at pass ends: the turn search fell back to two-pivot
    U-turns where no rolling turn fitted, and the links between separate runs met neighbouring passes (12 to 36 cm
    apart, by a boundary) with two 90° corners. In Sweep the planner now refuses any U-turn that pivots and gives up pass
    ends instead (shortened up to 3 m each, left unmowed, counted as unswept); the route preparation (`SweepJoins`) joins
    runs only by rolling curves, entering a pass later, leaving the previous one earlier, reversing it or leaving it out,
    with a pivot link only when none of these works. Logged per route (`route_sweep_joins`). A replay of the reported
    zone's plan: 30 pivots before, none after, 7.7 m of pass ends unmowed out of 740 m, coverage still validated.
- 1.48.14: Headlamp at full brightness for the Mammotion return to dock. The firmware lights the lamp dim when a return
    starts and the app did not raise it: the return was not one of the drives the lamp watches, and a lamp that already
    read on was left as it was. A return in the dark (the app's or the robot's own, state 14) now asks for full
    brightness at once and again 4 s later, and the drives ask for it even when the lamp is already on.
- 1.48.15: Finishing of the gaps without pivots. The short route over the areas a mowing left unmowed (**Prepare the
    finishing**) was planned with the fast turns and pivoted at most of its pass ends. It is now planned and joined like
    a Sweep mowing (1.48.13). Reference map, front-caster robot: 22 pivots to none on a 1 m band, 52 to none on a 3 m
    band, with slightly more of the gaps closed and a route about 25 % longer.
- 1.48.15 withdrawn in 1.48.16: the Sweep-style finishing made its preparation far too slow.
- 1.48.16: Missed spots picked up at the end of a mowing (Smart features → **Pick up missed spots**, on by default).
    The mowing ends after its last pass instead of driving home; the gaps of its real coverage get a few straight
    passes each, chosen in the order that mows the most area per metre driven, within what the battery leaves above
    the return and its reserve, and mowed with curved joins only before going home. Cheap on purpose: no coverage
    planning, only the gaps' outlines and the rolling curves' lengths.
- 1.48.17: The gateway mows on without the pilot for as long as its route lasts. The 20 min limit without a pilot is
    removed from the phone gateway: a pilot out of Wi-Fi range no longer stops the mowing. When the pilot comes back
    after giving up or restarting, it no longer throws away what the gateway did alone: it fetches the outcome of that
    route (stopping it first if it still runs) and credits the progress to the interrupted mowing, so the resume
    starts where the robot actually stopped instead of mowing that part again. Each mowing route handed to the gateway
    now saves the map from its edges to the prepared plan with the progress (`GatewayLegMap`).
- 1.48.18: Planning bench (adb only, `PlanningBenchReceiver`) replays a planning dump from scratch with `--es dump`
    (and `--es robot` for its envelope), timed per stage: navigation, coverage plan, route preparation. Phase 0 of
    the mowing run by the gateway: can the gateway phone plan on its own?
- 1.48.19: The planning bench's dump replay answers at once and logs its result (logcat `PlanningBench`): held for
    over a minute, the broadcast made the system close the pilot app as not responding.
- 1.48.20: Sweep planning fast again. The no-pivot search of 1.48.13 (pass ends given up rather than a pivot) tried every
    5 cm up to 3 m at each U-turn that could not roll, and evaluated again the lengths already refused: Sweep planning
    took 4 to 5 times longer, up to 72 s on the gateway phone for a small zone, and ran out of memory on the pilot when
    replayed. It now tries every 10 cm up to 1.5 m and skips the lengths already refused: about 3 times faster on the
    computer, still no pivot in place on the reference zones.
- 1.48.21: The app asks Android for the large heap (512 MB instead of 256 MB on both phones). Planning the large lawn
    again while the app held its map and route ran the pilot out of memory (the app closed). The gateway will need
    that room too once it runs the mowing itself.
- 1.48.22: The planning bench no longer switches the robot outline the app plans with (the robot link set it back
    during a replay, and a running mowing reads it): it plans with the phone's own outline and names it in its result.
- 1.48.23: Sweep planning about twice as fast again, and the gateway plans with the robot's real cut width.
    - The bench showed the pilot needing over a minute for the large lawn in Sweep. The no-pivot search now tries a
      few pass shortenings only (0, 0.3, 0.6 m, then just past the first search's limit and every 0.3 m up to 1.5 m)
      instead of every 10 cm: same number of passes, still no pivot in place, half the planning time.
    - The gateway set only the robot's outline, not its cut width, which the planner uses for some insets: it planned
      a Yuka mini's mowing with a LUBA 2's width. Needed before the gateway plans a mowing itself.
    - The bench names the outline and cut width it planned with.
- 1.48.24: Mowing run by the gateway, phase 1: the gateway accepts one mowing controller and pilot phones watching.
    - Capability `mission`. When told to expect its own headless pilot, the gateway lets it take control over loopback;
      the pilot that held control hands the robot over without a safety stop and watches.
    - While the controller holds control, other phones watch instead of being refused: robot messages and gateway
      events reach them; their robot commands are refused without ending their session or stopping the robot.
    - Watchers' mowing commands (stop, pause, resume, return, camera answer) go to the controller; stop is written by
      the gateway itself first, so it never depends on the controller.
    - Nothing expects the host yet (phase 3), so pilots see no change. Tests: `GatewayMissionTest`.
- 1.48.25: Transits through narrow strips keep the mower inside the outlines. When no link connected 50 cm from the
    borders, the transit fell back to the shortest path along them: on a transit to the front, the chassis was over the
    outline on half of its 47 m. It now tries 45 cm then 42 cm first (half the overhang, slightly shorter), and the
    front-caster transit is used only when it keeps no closer to the borders. Where two zones' outlines do not quite
    meet, the centre still crosses up to 10 cm outside them.
- 1.48.26: The slope compensation no longer switches itself off along a sloping fence. The remembered slope (and the
    uphill trim carried over from earlier passes) was dropped whenever the robot sat 8 cm uphill of its line, which is
    where it arrives after every U-turn onto a fence pass: on one leg it was dropped on 21 lines and then for the rest
    of the leg, and the passes along the fence ran with little uphill trim until the mower left the area, ran into a
    gate and lifted its front wheels. It is now dropped only when the robot keeps moving further off on that side
    (5 cm of driving), so a wrong expectation is still dropped as fast as before (bench: 0.20 m either way).
- 1.48.27: Transits keep to the middle of strips barely wider than the mower. On a return to the base, a 53 cm strip
    beside a parked car was driven along its car side (9 cm off its middle, the chassis over the outline) and the mower
    came out of the area next to the car. Where the ground left for the robot's centre is less than 60 cm across,
    the transit is now moved to its middle wherever the moved segments stay safe (on that return: from on the outline
    to 8 cm inside it, the strip's half-width; about 3 % more planning time).
- 1.48.28: The mowing passes keep the whole chassis inside the outlines shown on the map. They were planned on the
    placed outlines widened by half a chassis, so the outer lap's centre ran 5 cm inside the line shown and the chassis
    about 15 cm over it; with normal tracking error the centre itself crossed (at a front fence, 8–23 cm outside, into
    a gate). The passes now plan on the shown outlines moved in so the chassis side stays 10 cm inside; only the outer
    edges move (shared edges between zones stay), and the transits keep the whole surface. On a replayed mowing: no
    pass with the chassis over a line (was 29 m), closest centre 33 cm inside (was 16 cm), 10 % less pass length. The
    chassis ground of the plan checks is the transits' map, so a start by the base stays reachable.
- 1.49.1: In a strip barely wider than the mower, a transit keeps away from a Danger border instead of centring.
    By a parked car with a wall on the other side, bumping the wall does not matter but the car should not be touched;
    the robot's fix is also degraded there. With the car side marked Danger (Map → Border types), the transit keeps to
    the wall side as far as the safe ground goes: 12 cm between the chassis and the Danger side in a 55 cm strip,
    instead of 7 cm in the middle. Without a Danger portion the strip is still crossed along its middle.
    The Border types screen now draws the outlines shown on the map (the placed waypoints) instead of the robot's
    own, wider outlines; portions marked there still apply to the planning outlines (within 30 cm).
- 1.49.2: Border marks made on the outlines shown on the map also reach the transits where the planning outline is
    too far from them to match (more than 30 cm, as in a notch round a parked car): their Danger and Wall lines are
    taken from the shown outline. A car side marked Danger on the shown outline was otherwise left out.
- 1.49.3: The red STOP between the joysticks now stops the robot whatever is moving it (a move to the gate or the
    washing spot, any other run), like the STOP above the tabs. It only stopped joystick driving and did nothing otherwise.
- 1.49.4: Exact mowing paths are started from the map's Mowing zones panel, as a third choice beside Whole zones and
    Paint a zone: pick a recorded path, then Mow this path. The Run button is gone from the Correct the map list.
- 1.49.5: No banner at the top of the screen while an exact mowing path runs: the STOP bar above the tabs shows the
    path's name and progress and keeps the only STOP. The banner only comes back with the outcome once the run ends.
- 1.49.6: Exact mowing paths can be edited as waypoints: Correct the map → list → Edit on the path. Drag a point to move
    it, "+" adds one between two, tap a point then Delete this point; Undo, Discard and Validate as for the other edits.
    The robot drives straight between waypoints. A run interrupted before the edit starts again from the path's start.
- 1.49.7: In Correct the map, tapping an exact mowing path on the map opens it for waypoint editing (it only opened from
    the list before; a tap on it did nothing).
- 1.49.8: Danger borders are a hard limit for the whole chassis: no route, pass or start escape brings the chassis
    nearer than 9 cm to one. Transits still try to stay 0.8 m away first, but when nothing connects at that distance
    they no longer fall back to driving along the Danger line (a transit had run half the chassis over a parked car's
    outline). Ground enclosed by a Danger outline with lawn around it (the car itself) is never driven on. When a
    Danger border closes the only way (a car across a driveway), planning refuses and says so.
- 1.49.9: Exact mowing paths drive as slowly as the robot reliably moves (about 7.6 cm/s, pivots about 6.6°/s) to follow
    the line as closely as it can; steering is scaled down with the speed so it does not weave. Moves to a point (the
    drive back inside before a start, the base, the gate, the washing spot) keep the whole chassis off the Danger borders
    too: after a refused resume, the drive back inside had gone along a parked car's outline. Started next to a Danger
    border, such a move is refused: drive the robot clear by hand.
- 1.49.10: When a Danger border is what closes the way, the refusal says so alone ("A Danger border closes the way…")
    instead of adding the usual passage and map hints; when it is not, the Danger text is left out.
- 1.49.11: Correct the map: a point being dragged jumps onto a nearby point of another outline, a mowing path or its
    own outline (not its two neighbours), else onto a nearby line, so shared corners and edges line up exactly. The
    jump onto the mower still comes first.
- 1.49.12: Correct the map: with a point chosen, arrow buttons move it 5 cm per tap in the direction shown on screen,
    or move a whole side (Side 1 / Side 2: either side of the point, up to the next handle) drawn thick on the map.
    Each tap can be undone.
- 1.49.13: Wall and Danger marks move with their outline: when a map correction moves points (dragged, nudged,
    added), the marked portion follows to the new side; marks made before earlier corrections catch up at the next save.
    The planning now places marks on the corrected map, and a mark it can place nowhere is still kept from the routes
    by its own points instead of being dropped.
- 1.49.14: Map sync no longer abandons an outline because its start turn swung the robot's reported point past the
    outline: while the robot turns on the spot at the start (heading not yet confirmed), the reported point may move up to
    35 cm from where it was safe. A back-off after a stop now reads the heading once the robot has stopped turning, so it
    no longer reverses beside its target.
- 1.49.15: Border marks carried with a changed outline no longer go the long way round it (a car's Danger mark had
    grown to the whole edge of its area, and every move from inside the area was refused); a carry that would make a mark
    much longer leaves it as it was. Map sync waits for a fresh robot state before each start it tries, instead of
    refusing all the others as "older than 2 s". The joystick keeps driving when the robot reports "out of a task area"
    beyond the mapped zones. The map always shows a red STOP in its side bar (route, move, sync, return to base); the
    charging station dialog closes once Recharge is pressed and no longer carries its own stop.
- 1.49.16: The Border types screen draws marks that fit no current outline (their area deleted from the robot or
    recorded again) dashed at their own points; they still count for the routes, and can be tapped to retype or delete.
    Its note no longer says the marks have no effect on the routes.
- 1.49.17: Map sync reads only what changed: the robot's element list is always read, the elements already read in full
    during this session are kept, and only new ones are asked for (a reading after deleting an area now takes the list
    alone). Fetch map from the map screen still reads everything.
- 1.49.18: Map sync plans the drive to an outline's start as if the robot already had the area being synced, never
    leaving it out: the drive stays on the mapped ground, edges included, instead of a straight line beyond the mapped
    zones once the old copy of the area has been deleted.
- 1.49.19: Mow while driving: the robot being driven by a joystick renews the 30 s without input on every check, so the
    blades only stop 30 s after the last joystick input; the stop logs how long since the last input.
- 1.49.20: Map sync waits for the answer to a camera stop on the way to an outline's start, as on the outline itself:
    "Ignore" drives on, "Go round" (or no answer in 2 minutes) plans the drive round the object seen. Camera questions
    have their own notification channel: alarm sound on the alarm volume and their own vibration, ringing once per
    question.
- 1.49.21: Map sync waits up to 45 s for the robot to show a recorded element, reading its list every 3 s, before the
    explicit save, then up to 45 s again. Since 1.49.17 the list came back within a second of the end of the recording,
    before the robot had added the element (10-20 s), and the sync failed a complete outline.
- 1.49.22: Clearer stops: "Robot state / protection changed" now names the protection the robot raised (lifted,
    tilted, outside the task area…, with its self-check code) or the state it went to and the one expected, and a map
    sync that gives up on an outline says how far round it got and where the robot stands. After a lift, a map sync
    resumes only once the robot has been level, unprotected and still for 3 s: the lift protection arrives up to a
    second after the lift error, and the outline was resumed then abandoned on it.
- 1.49.23: Map corrections: "Drawn area" and "Drawn passage" place a new zone or passage point by point by tapping the
    map, like the drawn no-go (points dragged, "+" between two, undo); a drawn area is named "Drawn area N", renamed
    from the corrections list, and recorded in the robot by the sync like a driven one.
- 1.49.24: Map sync: a second back-off along an outline is measured along the whole outline, so it goes further back
    than the first one's resume point and the robot is found on the outline wherever it ends; when it is not, the
    message gives how far off the outline it stood and where.
    The 3 back-offs allowed count for one spot: once the outline is driven 2 m past the last stray, a new one gets 3
    again.
- 1.49.25: Map sync: refused at the start without an RTK fix or float ("drive the robot into the open first"): under a
    roof the position froze and every approach was planned from a wrong point.
- 1.49.26: Map sync: a drive that stops (approach refused or interrupted, outline stopped or not plannable) saves a
    planning dump (`files/planning-dumps`) with the ground it was checked on, the robot map, the pose, the RTK state and
    the line it followed, so the stop can be replayed exactly.
- 1.49.27: Map sync: before anything is deleted or driven, a known object (saved obstacle, or an object the camera
    stopped for in the last 14 days, people, animals and vehicles left out) within 10 cm of the chassis side along a zone
    or passage to record stops the sync, naming the object, where it is and how close; started again within 30 min, the
    sync goes on.
- 1.49.28: Camera: while the joystick drives forward, the live front camera view (camera window and Camera page) shows
    where the chassis sides will pass, curving with the steering like a car's reversing guides: red within 0.5 m of the
    bumper, amber to 1 m, green to 3 m, with marks across at 0.5, 1 and 2 m. Drawn through the camera calibration and the
    robot's motion gains; nothing while pivoting or reversing.
- 1.49.29: Map corrections: "Split" tool for a zone, synced or not: a line tapped across it (ends on the boundary, any
    bends) cuts it in two; the zone keeps the larger part (a correction like an edge redrawn) and the other part becomes
    a new zone "<name> part 2", renamed from the corrections list; the sync records both. Refused when the line leaves
    the zone or a part would be under 0.5 m².
- 1.49.30: Map sync: a passage being checked and recorded counts as ground along its own corridor (the stretch between
    the two zones it joins is not ground yet); a refused outline or passage names the saved obstacles the chassis would
    touch, how close and where. Map corrections: a passage drawn on the phone (not yet in the robot) opens by tapping it,
    its points dragged, added ("+") or deleted.
- 1.49.31: Gateway: "Keep the gateway awake" (was "Keep the screen on while piloting") is on by default and holds the
    screen on (dimmed) as long as the gateway runs, with or without a pilot: with the screen off, Android 14+ puts the
    Wi-Fi to sleep despite the Wi-Fi lock, and the pilot struggled to reconnect once it had let go. "Black screen when
    idle" keeps it dark.
- 1.49.32: Saved obstacles drawn on the correction map and the sync map, as on the main map (an obstacle refusing a
    passage could not be seen there). Camera: the wheel-path guides always show on camera 1, straight ahead while the
    joystick is idle, bending as it steers.
- 1.49.33: Map sync: the "outline beside a known object" check counts saved obstacles only, no longer camera stop
    photos: a photo carries the robot's position when it was taken, not the object's, so one taken on a passage blocked
    that same passage, often with a wrong label; a deleted obstacle no longer counts.
- 1.49.34: "Recharge" goes whatever is going on: joystick drive, a map sync or a test drive is stopped first, and the
    robot gets up to 5 s to leave its manual mode (which ignores the Mammotion return) before the return is sent.
- 1.49.35: "Recharge" from beyond the zones the robot holds (self-check 25, or off the planned surface), or when the
    return cannot start: the robot first moves, blades off, onto the nearest zone in its memory from which the dock can
    be reached (within 12 m, chassis clear of the edge), then the return is asked again, once.
- 1.49.36: Map sync: a passage with an end outside every area the robot holds (an area only drawn on the phone does
    not count) is refused before it is driven, with the end named: the robot ignores the end of recording there and
    saves nothing. Syncing the area first, in the same run, works.
- 1.49.37: Map sync: each passage end must lie at least 40 cm inside an area the robot holds. A passage drawn 10 cm
    inside an area ended, as driven, just outside it, and the robot saved nothing without an error.
- 1.49.38: Correction screen: the arrow buttons move any chosen point, or the side before or after it, while a new
    area, no-go zone or passage is drawn or a drawn passage is edited, as they already did for zone points and
    mowing paths. A tap on a point already placed chooses it instead of adding a point, and a dragged point stays chosen.
- 1.49.39: Map sync: a failed or stopped sync shows a Retry button that starts again the elements not yet in the
    robot, with the robot map read afresh, without going back to the list.
- 1.49.40: Correction screen: while a passage is drawn or edited, points where its sync would likely fail are red: an
    end less than 40 cm inside an area the robot holds, and both points of a segment passing over a saved obstacle.
- 1.49.41: Map sync: the envelope and corridor guard no longer stops a recording. A pivot at a corner of a zone outline
    swung the chassis corners past the planned strip and abandoned the recording after the robot had deleted the zone.
    The route is still planned clear of Danger borders and obstacles, and route deviation, blockage, bumper and
    camera still stop it.
- 1.49.42: Map sync: the share recorded follows the distance driven along the route, not the points passed: a
    straight passage showed 100 % from its first metre.
- 1.49.43: Mow while driving: a refused joystick input or a joystick stop by a temporary fault stops the wheels only.
    The blades stop at once only for a major problem (supervision, another run, battery floor, unexpected blade
    state, collision or positioning lock, bumper or contact); a temporary one (link stall, late robot state, write
    queue backed up, robot briefly out of manual mode) stops them only if it lasts more than 5 s.
- 1.49.44: Pilot through the gateway: with the app in the background and the robot charging on its base with nothing
    to do (no task, sync, recording, recharge cycle or resume) for 2 minutes, the robot link is closed, which ends the
    background service with its wake lock and high-performance Wi-Fi lock. The gateway keeps its own link; the app
    reconnects by itself when it comes back to the foreground.
- 1.49.45: The "Robot unlocked" note above the map bar no longer stays for good: it hides itself after 6 s, and a touch
    anywhere on it closes it at once. Every closable map note now closes on a touch, not only on its "OK".
- 1.49.46: Mowing an area drawn on the phone but not synced to the robot no longer stops at its edge. There the robot
    raises self-check 25 ("outside the task area") with nothing touched; the app took it for a collision, saved an
    estimated obstacle, backed off and replanned round it, then gave up. A 25 with the bumper and lift clear, beyond the
    robot's own zones (the Mammotion map, without the phone's added or changed areas), is now ignored during mowing, on
    the gateway (the leg carries the sections beyond the robot's map) and on the phone. Inside the robot's map, or with
    the bumper pressed or a contact code, it stops as before.
- 1.49.47: Faster route planning. Every orientation of a zone's passes was routed in full, its links and every U-turn
    checked against the chassis, although only one is kept: 3 front zones at 10 cm spacing took about 60 s on the pilot,
    95 % of it on U-turns of orientations never used. The passes of every orientation are now ranked first by their
    metres and number of turns, and only the 6 best are routed in full (`CoveragePlanner.ROUTED_ORIENTATIONS`). The same
    dump replayed gives the same route about 3 times faster.
- 1.49.48: Slopes: the passes along a sloping fence kept drifting off their line.
  - The slope compensation no longer switches itself off for the rest of a leg. Once 2 lines had dropped the slip
    expected from the phone tilt or the slope memory, the gateway stopped using it until the leg ended: one 34-minute
    mowing lost it after its 7th such line, and the passes ran with no expected slip at all. A wrong expectation is
    still dropped on each line where it pushes the robot off (`SLOPE_CONTRADICT_AWAY_M`), for that line only.
  - Slower on slopes: the heading comes about once a second, so at full speed the robot drives about 0.6 m before it
    sees its own heading, and on a slope that is when it gets pushed off its line. The gateway now drives at 0.25 m/s
    where the ground under the robot slopes 6° or more (phone levelled on its flat-ground reference), where the slip
    expected or remembered there reaches 3 %, or where the line holds 6° of uphill trim, and keeps that speed for
    1.5 m after the last such reading (`PathFollower.slopeSpeedLimit`). Failure reports add `slopeSlow` and `slopeDeg`.
  - Time left on the mowing bar: it fell faster than the clock. It divided the cutting metres left by the average
    cutting speed since the start, which lags behind when the pace changes (a slow start, then longer passes) and
    counted the metres skipped by a resume further on as cut in no time. It now uses the speed of the last 10 minutes
    of active time, skipped metres left out (`RecentCutRate`); the average since the start until those 10 minutes
    hold 3 minutes and 10 m of measurement.
- 1.49.49: The slope slow-down of 1.49.48 is switched off. In the field it triggered on flat ground as well, from slip
    remembered there, and at about 0.15 m/s the robot weaved: the heading swung about 27° every second and reversed every
    3 to 4 s, against about 7° a second at full speed on 1.49.47, and lines left their corridor. `PathFollower.slopeSpeedLimit`
    stays for a narrower trigger; the gateway no longer applies it. The rest of 1.49.48 is unchanged.
- 1.49.50: Weaving on flat passes. Since 1.49.48 the slip expected from the phone tilt was used again on every new line
    even where it was wrong every time (21 lines in one leg): each line started by steering for a slip that was not
    there, then dropped it, and the heading error on the straights was about 23° RMS against 6° once 1.49.47 had
    switched it off. It is now off for the rest of the leg after 2 lines in a row dropped it; a line that kept it for
    1 m or more resets the count (`PathFollower.SLOPE_CONTRADICT_LINES`, `SLOPE_HELD_LINE_M`), so an expectation wrong
    only on the downhill passes (front fence) stays in use. Failure reports add `slopeOff`.
- 1.49.51: The tilt expectation switched off by 1.49.50 stays off for the following legs for 20 minutes
    (`TiltSlip.OFF_MS`). Every recovery (route deviation, back-off, camera stop) starts a new leg, and each one drove
    2 more wrong lines before switching it off again: one leg failed 23 s after starting.
- 1.49.52: Over-steering and pivoting everywhere, flat ground included. The rotation gain the robot learns (degrees
    turned per steering unit, saved per robot and reused at each start) fell from 0.116 to 0.067 in two legs: it learnt
    from turns the robot did not obey (a full-lock turn ignored while self-check 25 was latched, pivots dragged
    against the steering). Reused, it steered about 1.7× too hard. A calibrated gain now ignores any rotation measured
    outside 0.6–1.6× of it (`DeadReckoning.LEARN_RATIO`); a robot learnt from the default keeps its first 5 samples
    free (`FREE_SAMPLES`). Gains saved before this version are dropped once at the first start, and the robot learns
    again from the default.
- 1.49.53: Self-check 25 on a passage no longer stops the mowing. On a passage between two areas the robot raised 25
    ("outside the task area") with nothing touched. The passage counted as part of the robot's own map, so the leg took
    it for a collision, found no room to back off, stopped the mowing, and every resume was refused until the robot
    was driven off by hand. The robot's own map used for 25 (`PointPlanner.beyondRobotMap`) now holds its zones only:
    on a passage, 25 with the bumper and lift clear is ignored by the gateway and the phone as beyond the map, and a
    start or resume there goes ahead. A passage still counts as mapped for everything else (no drive back inside).
- 1.49.54: The gateway runs the mowing (phases 2 to 5 of the plan). Once the pilot has planned a mowing, Start and
    Resume hand it over to the gateway phone instead of running it on the pilot:
  - The pilot saves the mowing's first checkpoint without moving, sends the gateway everything the mowing reads (map
    state files, the robot map cache, checkpoint and trail, mowing history and mowing settings; never an account,
    relay or pairing file: `MissionBundle`), then asks for the handover with the robot and the mowing settings.
  - The gateway's own copy of the app connects to its gateway service over loopback as the mowing controller,
    prepares the plan again and checks it is the pilot's plan, then resumes it (`MissionHosting`). Every recovery,
    bypass, pause, return and automatic resume is then decided on the gateway. If the plans differ, or the gateway
    does not answer within 3 minutes, the pilot runs the mowing itself as before.
  - The pilot watches: progress, trail, notifications and camera questions come from the gateway (`MissionMirror`);
    STOP, pause, resume and the camera answer are sent to it (the gateway writes the robot's stop itself first). It
    writes nothing to the robot, and drops its foreground notification: it can go to the background, restart or lose
    the Wi-Fi without stopping the mowing, and comes back as a watcher.
  - What the mowing learnt and did (checkpoint, trail, history, difficulties, slides, calibration) goes back to the
    pilot every 5 minutes and at the end; the pilot's own edits and settings are never overwritten.
  - Smart features has a switch "Gateway runs the mowing" (on) to go back to the pilot running it.
- 1.49.55: The pilot watching a mowing run by the gateway draws the planned route (what is left of it from the
    checkpoint), sends Recharge to the gateway (it pauses the mowing, its progress kept, then sends the robot home as the
    pilot's own Recharge does), and removes a notification once the gateway clears the incident behind it.
- 1.49.56: Fixes for the first mowing run by the gateway, which stopped 5 s after the handover and flooded both
    phones with "Unexpected stop":
  - The gateway's own mowing controller is let in as a watcher for a moment before taking over; the app on the
    gateway then took itself for a watcher and wrote nothing to the robot, so the blades were never confirmed off and
    the route stopped ("Blade stop not confirmed"). A controller's link is never a watching one now.
  - On the gateway running the mowing, its own forwarded notifications came back to it and were sent again, some
    9,000 times in a few seconds. It now takes only the watchers' commands from what it is sent.
  - A watching pilot no longer asks for the robot's signal strength (the gateway refused it and the pilot took the
    unanswered request for a link failure, dropping the link every few seconds); the gateway answers such a request
    as unavailable anyway. The mowing state sent every second is no longer written to the pilot's log.
  - A pilot that missed the end of the gateway's mowing (it came while the pilot was reconnecting) stayed in watch-only
    mode, wrote nothing to the robot and lost the telemetry every 46 s. Each connection now sets watching from how the
    gateway let the pilot in.

- 1.49.57: A short gap in the robot's positions while mowing (2.9 s without a position) ended the route ("Position
  missing or stale in automatic mode") and waited for a manual resume:
  - With the blades on, the tracking now stops the robot and waits up to 12 s for a fresh position (blades kept
    turning, as while they spin up), then carries on, as it already did with the blades off.
  - If the position does not come back, the stop is resumed automatically like the other passing faults.
  - The mowing bar at the bottom of the map no longer carries the pause and STOP buttons, which cut its text short;
    a pause button now sits under the red STOP of the map's side bar while a mowing runs.
  - Small obstacles (a clothes line pole) with a 0 margin: the mowing comes much closer.
    - The saved margin is used as is: the 12 cm minimum the planning added to every obstacle is gone.
    - No gap of the planner's own beyond the saved margin: a straight pass beside a small obstacle may bring the
      mower's side right up to it (it kept 20 cm plus the 12 cm minimum, and at least 35 cm from the centre), and the
      pass that would hit it bends round as tightly as the chassis allows (it kept 20 cm of drift room). Only the
      room the corners sweep when turning is kept. A drift onto the obstacle is stopped at contact by the tracking
      guards and recovered automatically (back-off, then back onto the route).
    - The tracking guard stops the robot only when its side reaches the obstacle's margin (it kept 4 cm more).
    - Obstacle radius down to 2 cm and sizes set in 1 cm steps (were 5 cm), so a thin pole can be saved at its real
      size. The map drawing and the "Driving past" figure show the new gap.
  - Map sync, front yard on 2026-12-20:
    - Recording an outline is tracked by the gateway, in a recording mode that keeps the robot recording (no manual
      mode, no blade command, the slow recording speeds). Tracked from the pilot over Wi-Fi, with the heading a second
      late and no slope handling, the robot weaved into the house wall and slid on the slope.
    - "No safe way to join the outline from here": the robot is driven to the start of the outline first and the join
      looked for again before the sync gives up.
    - Retry after a replaced zone was deleted first: the zone, now one to create, is found under its new key. The retry
      said "The robot map already holds the chosen elements" with the zone gone from the robot.
    - A joystick or bumper-mode write unconfirmed through the gateway (weak Wi-Fi) still stops the robot, but its
      "Unexpected stop" notification waits for the link to come back like any link loss.
- 1.49.58: Obstacles can be renamed: a name field at the top of a saved obstacle's sheet on the map (blank shows its
  kind, as before). Also the first build numbered for the changes installed at 11:06 under 1.49.57 (no gap round small
  obstacles, outline recording tracked by the gateway, the sync join, retry and joystick-notification fixes).
- 1.49.59: Pilot: the "robot connected" foreground notification shows only while this phone itself runs something that must
    go on in the background (a route, a move, a map sync, its own mowing, an automatic resume it waits for). It
    stayed up whenever the pilot was connected, the robot docked and the gateway running the mowings.
- 1.50.0: Mowing run by the gateway, 2026-12-20 13:05–13:08:
  - Self-check 25 with no contact and the bumper clear, the robot beyond the mapped zones: it drove off its path over
    the edge. Recovered as a trajectory exit (back inside, then back onto the route), never as a border contact. It was
    taken for one, then "handled as an obstacle" once the way back passed 2 m: an obstacle presumed there and the rest
    of the route repaired round it, skipping parts of the areas.
  - STOP from the watching pilot hands the robot back at once: the gateway kept the stopped mowing for 2 minutes, the
    pilot still only watching and dropping every joystick command without a word. The joystick used while watching
    now asks the gateway to stop and says so.
  - Gate with the gateway running the mowing: "Gate open" on the watching pilot (notification button or dialog)
    goes to the gateway, and the dialog shows there too. It did nothing, so STOP was the only way on.
  - A resume after the robot was moved by hand along a blades-off stretch (through the gate it waited at) goes on
    from where it stands, instead of turning round to drive back to where it stopped. No mowing is ever skipped.
  - Short sideways steps (up to 35 cm, turning 60° or more in and back out) in blades-off stretches are folded into
    the edge before, when that stays on the drivable surface: the route through the front gate had a 22 cm step
    costing two pivots of about 90° on every crossing.
  - Starting a mowing handed to the gateway: a write still queued as the pilot became a watcher, refused by the
    gateway (-1), no longer counts as a link failure. It stopped every new mowing with a disconnection error until
    Resume was pressed.
  - Log storage setting on the Logs page: Standard (last 5 launches), 1, 2, 5 or 10 GB per phone, from the next
    start of the app; the standard limits apply with less than 2 GB free.
- 1.50.1: A back-off still getting further goes on past its time limit (up to three times it); it gives up only
  once stuck for 4 s. 2026-12-20: reversing steadily at 5 cm/s out of a tight spot, stopped at 0.96 m of 1.5 m by
  the limit, a hard stop with the mowing interrupted.
  Wheel-path overlay on the camera: green nearest the mower, then amber, then red further out. Its curve while
  turning follows the robot's real turn when driving forward (about 0.6 of the pivot rate: full left/right at full
  speed drove a 1.7 m radius, drawn as 1.0 m), and no longer logs the calibration on every joystick move.
- 1.50.2: Mowing passes keep inside the outlines as drawn on the map, edits not yet synced included. 2026-12-22: an
  area enlarged on the phone after its sync was planned on the enlarged outline, then its passes were cut back to the
  points of the last sync, so the added corner and strip were never mowed.
- 1.51.0: A passage already in the robot can be changed on the correction map: tap near it, drag, add or delete its
  points, then Sync records it again on the new points and deletes the robot's old copy. Only passages drawn on the
  phone and not yet synced could be selected before.
- 1.51.1: A pilot that starts while the gateway runs a mowing finds the robot through the gateway and watches the
  mowing again. 2026-12-23: after a Wi-Fi drop the pilot restarted and searched before connecting; the gateway refused
  the search, so the pilot reported the robot as not advertising every 15 s and never reconnected (cloud position
  updates only, no route).
- 1.51.2: The obstacle question (ignore it or go round?) rings with a sound of its own, a rising three-note chime,
  instead of the phone's alarm sound; still on the alarm volume with its own vibration.
- 1.52.0: The obstacle watch can use the gateway phone's own camera, looking ahead through a right-angle prism, instead
  of the mower's video stream (Camera page → Obstacle camera). The pilot sets how the picture is turned, mirrored,
  levelled and cropped, checking each change on a still the gateway sends back, then calibrates distances with marks on
  the ground as for the mower's camera. The watch's horizon, close range and band ahead follow that calibration. No
  Mammotion cloud stream is needed; the gateway asks for the camera permission on its home screen.
- 1.52.1: the gateway phone camera's crops can go below 0 %, widening that side past the levelled picture (the part
  outside the camera's view stays black), so the view can be moved up or sideways instead of only cut down; a side can be cropped by up to 75 % (was
  45 %), keeping at least a tenth of the picture between opposite sides.
- 1.52.2: the photo after a bumper contact can be taken with the gateway phone's own camera (new "Gateway phone"
  choice): a still asked over the gateway link once the robot is still, framed as set on the Camera page, with no
  Mammotion account or cloud stream, so it also works in local mode. A restarted pilot's first picture request is no
  longer mistaken by the gateway for its previous one.
- 1.52.3: live picture from the gateway phone's own camera instead of the Mammotion cloud stream. With "Gateway phone"
  as the photo camera, the live view on the map, in manual control and in map sync shows the gateway's camera (about 2
  stills a second over the gateway link, framed as set up), also in local mode; the Camera page's gateway camera setup
  gains a "Live picture" switch. The pilot repeats its request every 20 s and the gateway stops 45 s after the last one.
  The pilot now assembles a few gateway photos at once, so live pictures never cost a stop photo.
- 1.52.4: the gateway phone's live picture is cut to what its camera really sees (the largest rectangle of the crop
  with no black corner left by a negative crop or the level), and the live view takes that picture's shape (between
  square and 2.4:1) so it fills the view without black bands. The watch still analyses the whole crop.
- 1.52.5: the gateway live picture no longer turns into a thin strip with a strong level and widened crops: the clear
  part is now found by trying every pair of rows of the crop (the largest black-free rectangle), instead of moving the
  corners in one at a time. On the Camera page the live picture keeps a box between 3:4 and 2.4:1, the picture fitted
  in it, so a tall clear part no longer runs off the screen.
- 1.52.6: the Camera page's live picture shows the whole crop with its lines, like a still, and a white frame around
  the part with no black corner, which the live view on the map, in manual control and in map sync shows. The gateway
  now sends the whole crop with that part's position, and the pilot cuts it out for the live views (a gateway on an
  older version still sends the cut picture, shown whole).
- 1.52.7: two build warnings gone: the obstacle photo wait reads the finished result with a plain await instead of
  an experimental coroutine call, and the Obstacles panel uses the auto-mirrored help icon. Release builds skip R8's optimisation passes
  (-dontoptimize; shrinking stays): R8 takes about 46 s instead of 77 s, for an APK of 44.5 MB instead of 42.8 MB.
- 1.52.8: the last build warnings gone: the compare and list icons are the auto-mirrored ones; the account password
  uses the secure Material field (characters hidden, no copy); the task replay slider uses the state form; the old
  Bluetooth notification callback, still needed on Android 12 and earlier, is marked as intended.
  The map's live window shows the gateway's whole crop, in the crop's own shape (it showed only the part with no
  black corner, which came out square). Live views also keep a crop taller than wide (it was
  forced square), down to 9:16; the map window fits its height to the screen, and the full-width views (manual
  control, map sync) stay at most 420 dp tall.
  A resume after the robot has drifted out of its task area (self-check 25, for example on RTK float) no longer
  needs driving back by hand: the short back-off into the area that starts it now runs under 25 when the bumper and
  lift sensors are clear, instead of stopping at once on it.
- 1.52.9: the map's live window shows the box the camera setup draws over the gateway's picture, from the horizon
  (yellow) down to the near row (red), between the sides of the band ahead (blue), in that box's shape, instead of
  the whole crop.
- 1.52.10: the status pill at the top of the map and mowing screens shows the gateway phone's battery temperature
  next to its battery level, orange from 45 °C (or 5 °C and below), red from 50 °C (or 0 °C), as the gateway alerts.
- 1.52.11: the map's status pill uses the whole width right of the back button, so the gateway temperature stays on
  one line instead of being squeezed down the pill's edge.
- 1.52.12: during a mowing, the robot reporting self-check 25 (outside the task area) with no contact code and the
  bumper and lift sensors clear is recovered as leaving the path (back inside, then back onto the route) wherever it
  stands, instead of as a contact when it stood inside the mapped zones: no false contact, blockage or bypass round
  an obstacle that is not there. A contact code or a pressed bumper or lift sensor still goes through the contact
  handling.
  Pausing a mowing from the map keeps the live camera view open (it closed with the end of the movement); the camera
  button still hides it.
- 1.52.13: a blades-off stretch of the route that starts while the robot still reports self-check 25 (outside the
  task area) with the bumper and lift clear, such as the link back onto the route after a back-off at an area's
  edge, drives on under that 25 until it clears or for 1.5 m at most, instead of stopping before its first move and
  ending the mowing until the robot was driven in by hand. A new 25, a contact or a bumper or lift bit stop as before.
- 1.52.14: with the robot already stopped between two parts of a route (the stop confirmation and the checks
  before docking), a gap of up to 10 s in the robot's reports is waited out instead of ending the run. The reports
  to the gateway had stopped for about 5 s in front of the base while the gateway phone's Wi-Fi was weak, and the
  mowing ended there without docking. Any other refusal still stops at once.
- 1.52.15: the live picture from the gateway's camera stays open for a pilot watching a mowing run by the gateway.
  The gateway's own mowing controller sent "no live picture" with every camera frame as the route ahead changed,
  closing the picture the pilot had asked for until its next request 20 s later; its frames no longer touch it.
- 1.52.16: one camera choice for the pilot's picture and the gateway's obstacle watch. With the gateway connected,
  the camera label on the live view is a switch: a tap moves both between the gateway phone's camera and the mower's
  camera (Mammotion stream), even while the picture is still loading. The photo camera tiles and the camera setup's
  obstacle camera tiles now set both too, so the pilot no longer shows one picture while the gateway watches another.
- 1.52.17: map sync retry after a zone was deleted first from the robot and its recording failed: the zone, kept on
  the phone as a zone to create under a new id, is now part of the retry. Before, only the old key was retried, so
  the zone was left out and a passage ending in it was tried alone and refused for ending outside the robot's areas.
- 1.52.18: a zone kept on the phone after its robot copy was deleted first takes the old zone's trace choice (along
  the mower's path or inset); the choices of zones drawn on the phone that no longer exist are dropped, since their
  ids are reused and the next zone inherited them, tracing it inside its line instead of along the mower's path.
- 1.52.19: two crops for the gateway phone camera, Normal and Cold pack in (the case bends with a cold pack inside
  and moves the picture), chosen on the camera setup. Each keeps its own turn, levelling, crop and calibration; the
  settings change the one selected, and switching sends it to the gateway like any other change.
- 1.52.20: correction map, editing a passage already in the robot: Validate stayed grey ("no change") once the
  passage had fewer than four points, for example cut down to its two ends. The preview's area sums, meant for
  closed outlines, failed on the line and emptied the whole preview; passages now skip them.
- 1.52.21: a synced passage keeps its drawn points on the phone, like an area: the robot's copy ends on the edge of
  the areas, so editing or syncing it again started with both ends refused as not inside an area. The drawn points
  are shown and are the base of later edits and syncs; routes still plan on the robot's own passage.
- 1.52.22: the correction editor shows a Delete button when an area, passage or no-go zone is selected. A shape
  drawn on the phone is removed at once (undoable from the message); an element of the robot's map is deleted from
  the robot after a confirmation, the same deletion as on the sync page.
- 1.52.23: a passage end now needs to be 25 cm inside an area the robot holds, down from 40 cm. The robot only
  requires the end inside its area; the margin covers stopping and RTK error.
- 1.52.24: the large live views from the gateway phone (manual control, driven recording, map sync) show the
  cropped box of the camera setup, like the window on the mowing map, instead of the whole picture.
- 1.52.25: a corrected zone whose new part outside its current copy and its neighbours is under the robot's smallest
  zone (5 m²) has its current copy deleted from the robot first. The robot keeps only that outside part, and driven in
  full the zone was ended without an error and not saved.
- 1.52.26: the gateway takes the camera settings set on the pilot (crop, Normal or Cold pack layout) whenever they
  differ from its own, instead of only when stamped later; the pilot also sends them each time it connects, obstacle
  watch armed or not.
- 1.52.27: when the robot ends a recording without saving the element (it sends no error), the sync failure says why
  when the app can tell: the robot's own error if one arrived during the sync, otherwise the robot rule the outline
  broke (too little area outside its existing zones, split into pieces, started inside a zone, passage end outside).  The robot's errors are shown on every pilot screen: a banner with the code, the time it happened, the meaning
  and the advice, until dismissed or 30 min old. Errors in the first error history after the app connects, dated in
  the last 30 min, are shown (never acted on) instead of being taken as old; a robot error dated during a failed
  map sync is added to its failure message when it arrives later.
- 1.52.28: the checks that follow the robot's own rules (passage ends 25 cm inside an area, the red ends in the
  correction editor, a zone started inside another, the new area outside existing zones) measure on the robot's own
  outlines, not the placed points kept on the phone: a passage end 30 cm inside the placed outline was 8 cm inside the
  robot's, and the robot silently refused to start recording it after the mower had driven there.  When the robot does not start a recording, the failure gives the likely reason (where the mower stood against
  the robot's own areas) and any robot error received during the sync.
- 1.52.29: a failed sync cancels a recording the robot kept open after ignoring its end (it stayed in its recording
  state until the app restarted). An unsaved passage says how deep inside the robot's own area the mower stopped.  Passage ends are measured along the passage: at least 40 cm of it inside the robot's area up to the end, and the
  end at least 15 cm from the area's side, so an end in a narrow lobe syncs; the robot had ignored ends 13 and 22 cm
  into wide areas.
- 1.52.30: a moved passage deletes the robot's current copy first, then records the new line (kept on the phone as a
  passage to create until recorded): the robot holds one passage between two areas and refused the new one (-1114
  "the channel already exists") after it had been driven in full.
- 1.52.31: a mowing whose stripes are all done shows 100 % as soon as the robot heads home: it showed 99 % for the
  whole return, the progress only being completed at the base's approach point.
- 1.52.32: pressing Mow while the mowing is handed over to the gateway shows "Starting the mowing" instead of the
  interrupted-mowing panel ("App closed or phone restarted during mowing" with Resume) until the gateway answers; and
  lift/tilt robot errors no longer show as a red error banner, since the lift handling resumes by itself.
- 1.53.0: a gateway-run mowing rides out a stall of the robot's reports: the telemetry watchdog waits for the gateway
  leg's own 12 s hold, a "valid telemetry timeout" is a passing fault resumed by itself, and the gateway keeps the
  mowing while its loopback link reconnects. A pilot only watching the gateway's mowing no longer posts "Unexpected
  stop" or "Return to base failed" when it loses the gateway. Transits are straightened where a straight line is safe
  and comes no closer to the outline: through the front gate the link stepped sideways at the passage's approach point
  (two pivots of about 90°). The caster drift detector no longer reads U-turn loops past 180° as turns against the
  steering, self-check 25 beyond the mapped zones is labelled "Robot outside its mapped area", not an obstacle, and
  a refused Bluetooth write on the gateway's link ("GATT write") is a passing fault: the mowing resumes by itself once
  the link is back, where it used to end.
- 1.53.1: after the Mammotion leave-dock (used when the charging robot ignores the exit), the app no longer carries on its
  straight exit: the firmware can leave the robot turned about 90°, and the exit then drove out of its corridor and the
  mowing was interrupted. Within 20 cm of the link point the route now starts from where the robot stands; otherwise the
  usual tracking turns it and brings it there, bumper watched. `DockLeaveHandoverTest`.
- 1.53.2: the STOP is always written (ported from upstream 1.20.0). After a failed, refused or timed-out Bluetooth write the
  blades OFF and the STOP stayed behind it and were never sent; they are now tried right away. A purge no longer drops a
  waiting STOP, which left every later stop of the connection without effect, a motion setpoint sent while a STOP waits is
  refused, and a refused frame gives its number to the next one (after a gap the robot ignores everything, STOP included).
  On the gateway too: its urgent stop (bumper, lift, error) survives a purge by the tracking, one at most waiting.
  `StopSequenceTest`, `RobotBleStopPathTest`, `GatewayTest`.
- 1.53.3: remaining safety guards ported from upstream 1.20.0 and 1.22.0. A STOP that keeps the link open now ends the
  back-off of the collision unlock, which went on reversing behind it. The joystick is refused while a back-off drives the
  robot. A firmware update starts only with the robot ready or charging, from a state read less than 2 min ago, and the
  version check of another robot is never reused. On a model whose cutting height is set with a knob, the height commands
  themselves refuse, not only the screens. `RobotBleEssaisTest`, `RobotBleManuelTest`, `RobotBleHoldHeightTest`,
  `CloudRobotActionsTest`.

Version 1.53.4: the dock's exit direction learnt on the gateway is kept. Each handover of a mowing put the pilot's older
  copy back on the gateway, and nothing returned what the gateway had learnt: every exit was averaged with the same two
  older ones. The line now has its own settings file (`dock_exit`), sent both ways with the mowing. Once two exits in a
  row agree on a direction, the older ones from before the dock turned are dropped. An exit by the Mammotion leave-dock
  teaches nothing. With the mower idle on its station, charging, the map offers "Set the station here" when its exits run
  12° or more from the direction its map records; answered, it comes back only if the dock turns further.
  A "dog" or "cat" that stops the robot has its size logged on the gateway, with whether a rule for small objects
  (under 15 cm both ways, wholly in view, under 60 %) would have let it pass. Nothing is ignored yet.
  `DockExitMemoryTest`, `DockExitKeptAcrossMapsTest`, `MissionBundleTest`, `SmallAnimalTest`.

Version 1.53.5: a pilot phone is let back in when the gateway's own link drops during a mowing. That link came back as an
  ordinary pilot, so the phone was refused as "busy with another pilot" and its Resume stayed greyed out until the
  gateway's mowing ended. The gateway's own pilot now keeps the mowing when its link returns, and other phones watch it.
  Blades found stopped within 5 s of a pause in the robot's reports are a passing fault: the mowing resumes by itself, as
  for the pause. Blades stopped at any other time still wait for the user. The resumes allowed after a congested
  Bluetooth link (8) or a tracking lost by the gateway (4) are counted in a row: 2 m away from the previous stop, the
  count starts again. They were counted over the whole mowing.
  A watching pilot shows the planned route the gateway follows: it was never sent, so a phone restarted during a mowing
  drew an older one or none, and no bypass. The pilot now asks for it whenever its own differs.
  `GatewayMissionTest`, `ReportStallTest`, `LinkStallTest`, `MissionMirrorTest`.

Version 1.53.6: a back-off that gets no further for 5 s is given up and the robot goes forward to rejoin its route. On a
  slope with a loose surface it crept back, slipped down again while straightening up, and kept at it: only 3 s without
  any movement counted as blocked, and the recovery then planned another back-off first. `BackOffProgressTest`.

Version 1.53.7: the gateway logs its Bluetooth link to the robot while driving (`gateway-log.jsonl`): every 5 s and at each
  stall, the write times, the queue, the signal, the longest silence of the robot and the connection interval, with the
  Wi-Fi channel and signal, the camera and the processor time at that moment. Logging only. `GattWatchTest`.

Version 1.53.8: the gateway's Bluetooth link entries, and a copy of its Wi-Fi ones, go to `files/gateway/gateway-log.jsonl` in
  the app's external folder, where adb can read them. 1.53.7 wrote them in the private folder, out of reach.

Version 1.53.9: driving by hand is no longer stopped when the wheels slip (long or wet grass): the status line says so, the
  spot is noted as slipping, and the robot drives on. The lift sensors, the bumper and the collision lock still stop it, and
  the autonomous routes are unchanged. In Sweep, two areas that touch are mowed as one when planning them apart would
  leave grass between them: a few turns fewer used to be worth a strip without any pass along the shared edge.
  `RobotBleManuelTest`, `CheaperApartTest`.

Version 1.53.10: the outline laps and the passes come closer to the outline where the ground is level or falls away from it:
  the robot's centre to 15 cm inside the line shown instead of a whole chassis side and 10 cm, which left a strip of grass
  uncut all round. The edges the robot slides towards (slides measured during its pivots), those with too few measurements
  and the Danger and Wall borders keep the previous margin; every border marked
  Danger or Wall counts, even one no outline matches any more. In Sweep, touching areas are never planned apart when that
  leaves more grass along their shared edge. `ShownInsideTest`, `ZoneMergeTest`.

Version 1.53.11: a mowing finished by the gateway no longer stays "Mowing interrupted, 99 %" on the pilot. Its final results
  were sent once, just as the link closed, and could be lost: the gateway now keeps them until the pilot has written them,
  even across a restart, and sends them again when the pilot opens the robot link; the link is also closed without cutting
  off the last messages. Mowings run by the gateway are recorded again in the history (none was since 2026-12-20), with
  their real coverage, so that missed spots are found and picked up at the end; not when only part of the mowing was
  measured. Parts of an area too narrow for the margin of the passes are no longer cut out of the plan: they keep a
  lane along their middle, the robot's centre inside the lines driven when mapping. Straight ones open at both ends can be
  mowed; an arm that ends blind or bends still gets no pass. Transits go through a part too
  narrow to pivot, in a line with at most one gentle bend, instead of a much longer way round, turning only where the whole robot has room at either end; never
  beside a Danger border (`NarrowRunsTest`). Along level Wall borders the centre comes to 20 cm inside
  the line (31 cm before); Danger borders are unchanged. `ShownInsideTest`, `MissionResultsTest`, `GatewayMissionTest`, `RobotBleDockResumeTest`.

Version 1.53.12: in Sweep, straight passes are added across the join of two selected areas that touch, where the border laps
  turned back on each side and left wedges of grass (`SeamPasses`). Each one is reached and left by a rolling curve, never a
  pivot; the ground too close to a border for that stays. A stub of pass is dropped rather than turned from in place
  (`SweepJoins`). The route preview fills the lawn up to its real edge, paler, under the lines driven when mapping: areas
  that overlap there looked barely touching, unlike on the direction picker and the history. `SeamPassesTest`,
  `SweepJoinsTest`.

Version 1.53.13: in Sweep, two selected areas that touch each keep their own best direction again. A sliver more grass left
  at their join was enough to mow both in one direction, across the long side of one of them; now that passes cross the
  join, only a real strip between the areas does that.

Version 1.53.14: the camera question of a mowing run by the gateway shows its frame again, in the dialog and in the
  notification. The gateway's question takes the place of the pilot's a moment later, and the frame already received stayed
  with the first one; it is now found among the frames kept (`CameraCheck.frameOf`). `CameraCheckTest`.

Version 1.53.15: a robot off its line no longer leaves a "Blockage" on the map, and those already recorded go: they say
  nothing of the ground, and made later bypasses and transits avoid the place. The stretch is still deferred to the end of
  the mowing (`DifficultyClassifier.offCourse`). A difficulty dismissed on the pilot while the gateway mows no longer comes
  back with its results (`DifficultyLog.keepDismissed`). `DifficultiesTest`, `DifficultyStoreTest`.

Version 1.53.16: the margin of an obstacle is now real room to drift. The routes still keep the whole chassis out of it, but
  the "outside the safe corridor" stop of a mowing was checked against that same edge, so a robot a few centimetres off a
  line beside an obstacle stopped whatever the margin. It now stops at the object itself, or 15 cm inside a larger margin,
  like the obstacle check (`TrajectoryPlanner.guardSurface`). A 0 margin is unchanged. The obstacle radius is set in steps
  of 1 cm up to 20 cm (5 cm before). `RoutePlanningTest`, `ObstacleSelectionTest`.

Version 1.53.17: laps come closer to Wall borders (retaining blocks): the robot's centre from 5 cm inside the line driven
  when mapping instead of 20 cm, never beyond the robot's own outline, and 15 cm instead of about 30 where the ground
  falls towards the wall or was not measured. This also mows the wedge left where two areas meet along a wall. Danger
  borders, unmarked edges and turns are unchanged (`ShownInside`, `LevelEdges`). Two touching areas keep their own
  directions in Sweep for up to 0.5 % of grass more left (0.2 % before). A mowing run by the gateway sends its results to
  the pilot as soon as it is at rest: for two minutes after docking, the pilot could show a finished mowing as
  interrupted. `ShownInsideTest`.

Version 1.53.18: the pickup of missed spots at the end of a mowing no longer gives up on all of them when the robot cannot
  get to one. The route over the chosen passes was prepared as a whole: a single pass the chassis could not reach
  refused it, and the robot went home without mowing any. The passes are then tried one by one and only those refused are
  left out (`SpotPickup.prepared`); the log gives how many could be reached. In Sweep, a missed spot that can only be
  reached or left by turning on the spot is no longer picked up (`SpotPickup.requireRolling`). `SpotPickupTest`.
