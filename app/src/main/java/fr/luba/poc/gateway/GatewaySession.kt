package fr.luba.poc.gateway

import fr.luba.poc.quietly
import fr.luba.poc.vision.PhoneCamera
import fr.luba.poc.vision.PhoneCameraSettings
import fr.luba.poc.vision.CameraGeometry
import fr.luba.poc.Clock
import fr.luba.poc.autonomy.LegFrames
import fr.luba.poc.ble.RobotLink
import fr.luba.poc.gateway.GatewayProtocol.Frame
import fr.luba.poc.i18n.tr
import fr.luba.poc.map.PhoneGravity
import fr.luba.poc.vision.GatewayVision
import fr.luba.poc.vision.KnownDiscs
import fr.luba.poc.vision.CameraCheck
import fr.luba.poc.vision.PathAhead
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Blocking BLE search: calls [onResult] for each LUBA seen during [durationMs]. */
fun interface GatewayScanner { fun scan(durationMs: Long, onResult: (name: String, address: String, rssi: Int) -> Unit) }

/** Opens the local BLE link (GATT) to the robot. */
fun interface GatewayLinkFactory { fun open(address: String, listener: RobotLink.Listener): RobotLink? }

/**
 * One control session on the gateway side (phone mounted on the robot), on a dedicated thread, plugged into the shared
 * robot link [robot]. The pilot alone decides the commands; the gateway only decides to stop when the pilot goes silent
 * or drops the connection without an intentional close.
 *
 * Refusals and failures sent to the pilot (DENIED, FAILURE) are wire texts: they stay in French and the pilot
 * translates them at display ([GatewayWireText]). [report] texts are for this phone's screen and use [tr].
 */
class GatewaySession(
    private val socket: Socket,
    private val code: String,
    private val limiter: AttemptLimiter,
    private val robot: GatewayRobot,
    private val scanner: GatewayScanner,
    private val report: (String) -> Unit,
    private val scanMs: Long = 6000,
    private val silenceMs: Long = GatewayProtocol.SILENCE_MS,
    /** Reads the health state of the gateway phone (null: not reported). Called on the writer thread. */
    private val health: (() -> GatewayHealth?)? = null,
    private val healthMs: Long = GatewayProtocol.HEALTH_MS,
    /** Tilt of the gateway phone and its age in ms (null: no sensor); sent with the health every [tiltMs]. */
    private val tilt: (() -> Pair<PhoneGravity, Int>?)? = null,
    private val tiltMs: Long = GatewayProtocol.TILT_MS,
    /** Takes the mowing controller's place ([GatewayAdmission.promote]) on a [GatewayProtocol.MISSION_HOST] frame. */
    private val promote: (GatewaySession) -> Boolean = { false },
    /** The pilot holding the robot hands the mowing over ([MissionControl.HANDOVER], its JSON argument). */
    private val handover: (String) -> Unit = {},
) {
    private val outbox = LinkedBlockingQueue<Frame>()
    @Volatile private var finished = false
    @Volatile private var attached = false
    @Volatile private var legPilot = false
    /** This pilot armed the camera watch ([GatewayProtocol.VISION]): disarmed when it leaves. */
    @Volatile private var visionArmed = false
    @Volatile var authenticated = false
        private set
    val peer: String = socket.inetAddress?.hostAddress ?: "?"
    /** Same phone (the gateway's own headless pilot, which runs a mowing: [GatewayProtocol.MISSION_HOST]). */
    val loopback: Boolean = socket.inetAddress?.isLoopbackAddress == true

    /**
     * Watching a mowing run by the gateway ([GatewayProtocol.CAP_MISSION]): robot notifications and events only, every
     * robot command refused, never a safety stop when it leaves. Set by [GatewayAdmission] before [run], or later by
     * [demote].
     */
    @Volatile var watcher = false
        internal set
    /** This session runs the mowing ([GatewayProtocol.MISSION_HOST] accepted). */
    @Volatile var controller = false
        private set

    /** Safety stop outcome, for the gateway screen and tests. */
    @Volatile var emergencyOutcome: String? = null
        private set

    private fun send(type: Int, payload: ByteArray = ByteArray(0)) { if (!finished) outbox.offer(Frame(type, payload)) }
    private val scanning = AtomicBoolean(false)

    /** Closes the session after sending the pending frames (gateway stopped: the pilot was already told). */
    fun close() { outbox.offer(Frame(CLOSE_AFTER_FLUSH)) }

    /**
     * The mowing controller took the place ([GatewayAdmission.promote]): this pilot hands the robot over without a
     * safety stop (the mowing goes on) and watches from now on; told by a [GatewayProtocol.ROLE_EVENT].
     */
    fun demote() {
        if (watcher) return
        watcher = true
        if (attached) { attached = false; robot.detachWithResult(pilot, emergency = false) }
        if (authenticated) robot.watch(pilot)
        pilot.event(GatewayProtocol.ROLE_EVENT, GatewayProtocol.ROLE_WATCHER)
        report(tr("Pilot $peer now watches the mowing run by the gateway", "Le pilote $peer suit maintenant la tonte menée par la passerelle"))
    }

    /** [GatewayProtocol.MISSION_HOST]: the gateway's own pilot runs the mowing from this session; refused to any other. */
    private fun takeControl() {
        if (!loopback || !promote(this)) { refuseCommand(); return }
        controller = true
        if (watcher) { watcher = false; robot.unwatch(pilot) }
        pilot.event(GatewayProtocol.ROLE_EVENT, GatewayProtocol.ROLE_CONTROLLER)
        report(tr("The gateway's own pilot runs the mowing", "Le pilote propre de la passerelle mène la tonte"))
    }

    /** A watcher's frame: mowing commands only, every robot command refused (wire text). False ends the session. */
    private fun watching(frame: Frame): Boolean {
        when (frame.type) {
            GatewayProtocol.PING -> GatewayProtocol.pingTime(frame)?.let { PilotClock.sample(it) }
            GatewayProtocol.CLOSE -> return false
            GatewayProtocol.MISSION_CONTROL -> if (!resultsWritten(frame) && !robot.missionControl(pilot, frame.payload)) refuseCommand()
            GatewayProtocol.MISSION_HOST -> takeControl()
            // Search: the robot the gateway holds, then the end of the search, never a Bluetooth search. 2026-12-23: a pilot
            // restarted away from home searched before connecting; refused, it waited out every search with no robot ("does
            // not advertise") and never connected, so it never became a watcher of the mowing.
            GatewayProtocol.SCAN -> {
                robot.connected()?.let { (name, address, rssi) -> send(GatewayProtocol.SCAN_RESULT, GatewayProtocol.scanResult(name, address, rssi)) }
                send(GatewayProtocol.SCAN_END)
            }
            // A write gets its answer (the pilot waits for it), refused; so does a signal reading (no robot link of its own).
            GatewayProtocol.WRITE -> pilot.written(-1)
            GatewayProtocol.RSSI -> pilot.rssi(0, -1)
            // Watching changes nothing on this phone's camera watch, which follows the controller; the phone camera's
            // settings and preview requests are taken from a watcher too (the gateway may be hosting the mowing).
            GatewayProtocol.VISION -> phoneCamera(frame.payload)
            LegFrames.LEG_HELLO -> Unit
            else -> refuseCommand()
        }
        return true
    }

    /** [MissionControl.RESULTS_WRITTEN]: taken from a watcher or the pilot holding the robot; false for any other action. */
    private fun resultsWritten(frame: Frame): Boolean {
        if (frame.payload.firstOrNull()?.toInt() != MissionControl.RESULTS_WRITTEN) return false
        frame.payload.copyOfRange(1, frame.payload.size).toString(Charsets.UTF_8).toLongOrNull()?.let { robot.resultsWritten(it) }
        return true
    }

    /** Phone camera settings and preview request at the end of a VISION frame ([PhoneCamera], 1.52.0 on). */
    private fun phoneCamera(payload: ByteArray) {
        if (payload.size <= 1) return
        val parts = payload.copyOfRange(1, payload.size).toString(Charsets.UTF_8).split('#')
        parts.getOrNull(8)?.let(PhoneCameraSettings::decode)?.let { PhoneCamera.offer(it, fromPilot = !loopback) }
        parts.getOrNull(9)?.toIntOrNull()?.let { PhoneCamera.previewAsked(it) }
        // Older pilots send no live field: the live picture is left as it is. The gateway's own mowing controller
        // (loopback) never shows it and says so in every camera frame it sends as the route ahead changes:
        // 2026-12-25 it closed the live picture a pilot watching the mowing had asked for, again and again.
        PhoneCamera.liveRequest(parts.getOrNull(10), fromThisPhone = loopback)?.let { PhoneCamera.liveAsked(it) }
    }

    // An event, not FAILURE: a FAILURE ends the pilot's link.
    private fun refuseCommand() = pilot.event(GatewayProtocol.REFUSED_EVENT, MissionControl.WATCH_ONLY)

    private val pilot = object : GatewayPilot {
        // A pilot that did not announce autonomous tracking (older version) receives none of its frames: it would take them for a fault.
        override fun frame(type: Int, payload: ByteArray) { if (legPilot) send(type, payload) }
        override fun discovering() = send(GatewayProtocol.DISCOVERING)
        override fun ready(mtu: Int) = send(GatewayProtocol.READY, GatewayProtocol.ints(mtu))
        override fun lost(code: Int, reason: String) = send(GatewayProtocol.LOST, GatewayProtocol.ints(code) + reason.toByteArray(Charsets.UTF_8))
        override fun failure(reason: String) = send(GatewayProtocol.FAILURE, reason.toByteArray(Charsets.UTF_8))
        override fun written(code: Int, gattMs: Int) = send(GatewayProtocol.WRITTEN, GatewayProtocol.ints(code, gattMs))
        override fun rssi(rssi: Int, code: Int) = send(GatewayProtocol.RSSI_RESULT, GatewayProtocol.ints(rssi, code))
        override fun notification(bytes: ByteArray) = send(GatewayProtocol.NOTIFY, bytes)
        override fun photo(chunks: List<ByteArray>) = chunks.forEach { send(GatewayProtocol.VISION_PHOTO, it) }
        override fun event(kind: String, text: String) {
            val bytes = "$kind\n$text".toByteArray(Charsets.UTF_8)
            send(GatewayProtocol.EVENT, bytes.copyOf(minOf(bytes.size, GatewayProtocol.MAX_PAYLOAD)))
        }
    }

    /** Runs the session until it ends; throws no exception. */
    fun run() {
        var intentional = false
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = silenceMs.toInt()
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
            val nonce = ByteArray(GatewayProtocol.NONCE_BYTES).also { SecureRandom().nextBytes(it) }
            GatewayProtocol.write(output, GatewayProtocol.CHALLENGE, byteArrayOf(GatewayProtocol.VERSION.toByte()) + nonce)
            val hello = GatewayProtocol.read(input)
            val now = Clock.now()
            if (limiter.blocked(now)) { refuse(output, "Trop d'essais : attendre une minute"); return }
            val proof = hello.payload.drop(1).toByteArray()
            if (hello.type != GatewayProtocol.HELLO || hello.payload.isEmpty() || hello.payload[0].toInt() != GatewayProtocol.VERSION) {
                refuse(output, "Version de passerelle différente : mettre à jour les deux téléphones"); return
            }
            if (!GatewayProtocol.verify(code, nonce, proof)) { limiter.failed(now); refuse(output, "Code de passerelle incorrect"); return }
            authenticated = true
            GatewayProtocol.write(output, GatewayProtocol.WELCOME, GatewayProtocol.welcome(role = GatewayProtocol.ROLE_WATCHER.takeIf { watcher }))
            report(if (watcher) tr("Pilot watching the mowing: $peer", "Pilote qui suit la tonte : $peer") else tr("Pilot connected: $peer", "Pilote connecté : $peer"))
            if (watcher) robot.watch(pilot)
            Thread({ writeLoop(output) }, "gateway-writer").apply { isDaemon = true }.start()
            while (true) {
                val frame = try { GatewayProtocol.read(input) } catch (_: SocketTimeoutException) {
                    report(tr("Pilot silent for ${silenceMs / 1000.0} s", "Pilote muet depuis ${silenceMs / 1000.0} s")); break
                }
                if (watcher) { if (watching(frame)) continue; intentional = true; break }
                when (frame.type) {
                    GatewayProtocol.PING -> GatewayProtocol.pingTime(frame)?.let { PilotClock.sample(it) }
                    GatewayProtocol.SCAN -> scan()
                    GatewayProtocol.OPEN -> {
                        val (address, name) = GatewayProtocol.parseOpen(frame)
                        val refused = if (attached) "Liaison robot déjà ouverte" else robot.attach(pilot, address, name)
                        if (refused != null) send(GatewayProtocol.FAILURE, refused.toByteArray(Charsets.UTF_8)) else {
                            attached = true
                            if (!controller) robot.pendingResults().forEach { pilot.event(GatewayProtocol.MISSION_RESULTS_EVENT, it) }
                        }
                    }
                    GatewayProtocol.WRITE -> robot.write(pilot, frame.payload)
                    GatewayProtocol.RSSI -> robot.readRssi(pilot)
                    GatewayProtocol.RELINK -> if (attached) robot.relink(pilot)
                    GatewayProtocol.CLOSE -> { intentional = true; break }
                    LegFrames.LEG_HELLO -> legPilot = true
                    // Mowing frames from the usual pilot: refused, never a reason to end the session (safety stop), except
                    // handing the mowing over to the gateway while it holds the robot.
                    GatewayProtocol.MISSION_CONTROL -> if (resultsWritten(frame)) Unit else if (attached && frame.payload.firstOrNull()?.toInt() == MissionControl.HANDOVER)
                        handover(frame.payload.copyOfRange(1, frame.payload.size).toString(Charsets.UTF_8)) else refuseCommand()
                    // The gateway's own pilot back on a free place after its link closed: the mowing is still its own.
                    GatewayProtocol.MISSION_HOST -> takeControl()
                    LegFrames.LEG_ACCESSORY -> if (attached) robot.accessory(pilot, frame.payload)
                    GatewayProtocol.VISION -> {
                        visionArmed = frame.payload.firstOrNull() == 1.toByte()
                        // Saved obstacles after the armed byte (pilot 1.33.8 on); an older pilot sends none.
                        val text = if (frame.payload.size > 1) frame.payload.copyOfRange(1, frame.payload.size).toString(Charsets.UTF_8) else ""
                        val parts = text.split('#')
                        GatewayVision.knownDiscs = KnownDiscs.decode(parts[0])
                        // Camera geometry measured on the pilot (1.34.18 on), after a '#'; kept as is when absent.
                        parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.let(CameraGeometry::decode)?.let { CameraGeometry.current = it }
                        // Route ahead and outline being recorded (1.34.27 on): empty for an older pilot.
                        PathAhead.pilotRoute = parts.getOrNull(2)?.takeIf { it.isNotBlank() }?.let(PathAhead::decode).orEmpty()
                        PathAhead.outline = parts.getOrNull(3)?.takeIf { it.isNotBlank() }?.let(PathAhead::decode).orEmpty()
                        // Zone recorded through plants (1.34.30 on).
                        PathAhead.throughPlants = parts.getOrNull(4) == "P"
                        // "Seek weeds" mowing (1.38.0 on).
                        PathAhead.seekWeeds = parts.getOrNull(5) == "W"
                        // Areas of the map the robot may drive in (1.45.2 on).
                        PathAhead.areas = parts.getOrNull(6)?.takeIf { it.isNotBlank() }?.let(PathAhead::decodeAreas).orEmpty()
                        // Detections the user said to ignore, for the current task (1.45.12 on).
                        PathAhead.ignored = parts.getOrNull(7)?.takeIf { it.isNotBlank() }?.let(CameraCheck::decode).orEmpty()
                        phoneCamera(frame.payload)
                        GatewayVision.pilotArmed(visionArmed)
                    }
                    else -> {
                        // Autonomous tracking: only once the robot link was opened by this pilot, which announced it.
                        if (attached && legPilot && robot.autonomy.onFrame(frame.type, frame.payload)) Unit
                        else { send(GatewayProtocol.FAILURE, "Trame inconnue ${frame.type}".toByteArray(Charsets.UTF_8)); break }
                    }
                }
            }
        } catch (error: Exception) {
            if (authenticated) report(tr("Pilot disconnected: ${error.message ?: error.javaClass.simpleName}",
                "Pilote déconnecté : ${error.message ?: error.javaClass.simpleName}"))
        } finally {
            finished = true
            robot.unwatch(pilot)
            if (visionArmed) { visionArmed = false; GatewayVision.knownDiscs = emptyList(); PathAhead.pilotRoute = emptyList(); PathAhead.outline = emptyList(); PathAhead.areas = emptyList(); PathAhead.ignored = emptyList(); PathAhead.throughPlants = false; PathAhead.seekWeeds = false; GatewayVision.pilotArmed(false) }
            if (attached) {
                val detached = robot.detachWithResult(pilot, emergency = !intentional)
                val outcome = detached.outcome
                // Autonomous tracking in progress and Wi-Fi lost: the robot carries on alone, no safety stop was written.
                val autonomous = !intentional && detached.missionContinued
                if (intentional) report(tr("Pilot left (intentional close); Bluetooth link kept", "Pilote parti (fermeture volontaire) ; liaison Bluetooth conservée"))
                else if (autonomous) {
                    emergencyOutcome = tr("autonomous tracking continued without pilot", "suivi autonome poursuivi sans pilote")
                    report(tr("Pilot lost during autonomous tracking: the robot carries on alone", "Pilote perdu pendant un suivi autonome : le robot continue seul"))
                }
                // null: pilot already unplugged by the gateway stop, which wrote the safety stop.
                else if (outcome == null) emergencyOutcome = tr("stop already handled when the gateway stopped", "arrêt déjà traité à l'arrêt de la passerelle")
                else { emergencyOutcome = outcome; report(tr("Safety stop: ${GatewayWireText.display(outcome)}", "Arrêt de sécurité : $outcome")) }
            }
            outbox.clear(); outbox.offer(Frame(-1))
            quietly { socket.close() }
        }
    }

    private fun writeLoop(out: DataOutputStream) {
        var lastSent = Clock.now()
        var lastHealth = 0L
        var lastTilt = 0L
        var cached: GatewayHealth? = null
        fun sendHealth(base: GatewayHealth, now: Long) {
            val measured = tilt?.let { runCatching { it() }.getOrNull() }
            GatewayProtocol.write(out, GatewayProtocol.HEALTH, base.copy(gravity = measured?.first, gravityAgeMs = measured?.second ?: 0).encode())
            lastSent = now; lastTilt = now
        }
        try {
            while (true) {
                val frame = outbox.poll(GatewayProtocol.PING_MS, TimeUnit.MILLISECONDS)
                if (frame?.type == -1) return
                if (frame?.type == CLOSE_AFTER_FLUSH) {
                    // Closed with frames of the pilot still unread, the connection is reset and the last frames sent may be
                    // lost: our side is closed first, the pilot then closes its own.
                    quietly {
                        socket.shutdownOutput()
                        // The reading side ends ([run], -1 queued) as soon as the pilot has closed.
                        val until = Clock.now() + CLOSE_WAIT_MS
                        while (Clock.now() < until) if (outbox.poll(100, TimeUnit.MILLISECONDS)?.type == -1) break
                    }
                    quietly { socket.close() }; return
                }
                val now = Clock.now()
                if (health != null && now - lastHealth >= healthMs) {
                    val read = health
                    lastHealth = now
                    cached = runCatching { read() }.getOrNull()
                    cached?.let { sendHealth(it, now) }
                } else if (tilt != null && now - lastTilt >= tiltMs) cached?.let { sendHealth(it, now) }
                if (frame != null) { GatewayProtocol.write(out, frame.type, frame.payload); lastSent = now }
                else if (now - lastSent >= GatewayProtocol.PING_MS) { GatewayProtocol.write(out, GatewayProtocol.PING); lastSent = now }
            }
        } catch (_: Exception) { quietly { socket.close() } }
    }

    private fun refuse(output: DataOutputStream, reason: String) {
        report(tr("Connection refused ($peer): ${GatewayWireText.display(reason)}", "Connexion refusée ($peer) : $reason"))
        quietly { GatewayProtocol.write(output, GatewayProtocol.DENIED, reason.toByteArray(Charsets.UTF_8)) }
    }

    private fun scan() {
        // Robot already held by the gateway: it no longer advertises, report it directly.
        robot.connected()?.let { (name, address, rssi) ->
            send(GatewayProtocol.SCAN_RESULT, GatewayProtocol.scanResult(name, address, rssi)); send(GatewayProtocol.SCAN_END); return
        }
        // One search at a time: the one in progress will send the end of search.
        if (!scanning.compareAndSet(false, true)) return
        Thread({
            // Search impossible (Bluetooth off on the gateway…): reason sent to the pilot (wire text), not an empty list.
            val failure = try {
                scanner.scan(scanMs) { name, address, rssi -> send(GatewayProtocol.SCAN_RESULT, GatewayProtocol.scanResult(name, address, rssi)) }
                null
            } catch (error: Exception) { error.message ?: error.javaClass.simpleName }
            failure?.let { report(tr("Bluetooth search: ${GatewayWireText.display(it)}", "Recherche Bluetooth : $it")) }
            scanning.set(false)
            if (failure != null) send(GatewayProtocol.FAILURE, failure.toByteArray(Charsets.UTF_8)) else send(GatewayProtocol.SCAN_END)
        }, "gateway-scan").apply { isDaemon = true }.start()
    }

    private companion object {
        /** Internal marker of the send queue: close the socket once the previous frames are sent. */
        const val CLOSE_AFTER_FLUSH = -2
        /** Time left to the pilot to read the last frames before the socket is closed. */
        const val CLOSE_WAIT_MS = 1500L
    }
}

/**
 * A single control session at a time. The same phone coming back (Wi-Fi down for a moment, automatic reconnection)
 * while its previous session ends — silence of [GatewayProtocol.SILENCE_MS] then safety stop — waits for it to free the
 * place, at most [waitMs], receiving PINGs; another phone is refused.
 *
 * Mowing run by the gateway ([GatewayProtocol.CAP_MISSION]): while the mowing controller (the gateway's own headless
 * pilot) holds the place, other phones are admitted as watchers ([GatewaySession.watcher], at most [MAX_WATCHERS]).
 * Once [expectHost] is called, a loopback connection is admitted as a watcher too, then takes the place with
 * [GatewayProtocol.MISSION_HOST] ([promote]); the pilot that held it watches from then on. Expected until the mowing is
 * over: its link may close and come back (2027-01-01: back on the free place as an ordinary pilot, it kept the other
 * phone out as "busy" for two minutes, its Resume greyed out).
 */
class GatewayAdmission(private val report: (String) -> Unit, private val waitMs: Long = WAIT_MS) {
    @Volatile var current: GatewaySession? = null
        private set
    private val watchers = LinkedHashSet<GatewaySession>()
    /** The gateway's own pilot runs a mowing, or is about to connect for it: its loopback connection gets in. */
    @Volatile private var hostExpected = false

    fun expectHost(expected: Boolean = true) { hostExpected = expected }

    /** Sessions watching the mowing. */
    fun watching(): List<GatewaySession> = synchronized(this) { watchers.toList() }

    /** The place, or a watcher's seat while the controller runs the mowing (or for the expected host); else who holds it. */
    private fun claim(session: GatewaySession): GatewaySession? = synchronized(this) {
        val holder = current
        when {
            holder == null -> { current = session; null }
            (holder.controller || (hostExpected && (session.loopback || holder.loopback))) && watchers.size < MAX_WATCHERS -> {
                session.watcher = true; watchers += session; null
            }
            else -> holder
        }
    }

    /** True if [session] gets the place (to give back with [release]); otherwise the refusal was sent and the socket closed. */
    fun admit(session: GatewaySession, client: Socket): Boolean {
        var busy = claim(session) ?: return true
        if (busy.peer == session.peer) {
            report(tr("Reconnection of ${session.peer}: waiting for its previous session to end", "Reconnexion de ${session.peer} : attente de la fin de sa session précédente"))
            val deadline = Clock.now() + waitMs
            try {
                val out = DataOutputStream(client.getOutputStream())
                while (Clock.now() < deadline) {
                    GatewayProtocol.write(out, GatewayProtocol.PING)
                    Thread.sleep(GatewayProtocol.PING_MS)
                    busy = claim(session) ?: return true
                }
            } catch (_: Exception) { quietly { client.close() }; return false }
        }
        report(tr("Connection of ${session.peer} refused: a pilot is already connected (${busy.peer})",
            "Connexion de ${session.peer} refusée : un pilote est déjà connecté (${busy.peer})"))
        quietly {
            GatewayProtocol.write(DataOutputStream(client.getOutputStream()), GatewayProtocol.DENIED, BUSY.toByteArray(Charsets.UTF_8))
        }
        quietly { client.close() }
        return false
    }

    /**
     * [session], a loopback watcher admitted for the expected host, takes the place: the pilot holding it hands the
     * robot over without a safety stop and watches ([GatewaySession.demote]). Already holding it (link closed, then back):
     * it keeps it. False otherwise.
     */
    fun promote(session: GatewaySession): Boolean {
        val previous = synchronized(this) {
            if (!session.loopback || !hostExpected) return false
            if (session === current) return true
            if (session !in watchers) return false
            watchers -= session
            val held = current
            current = session
            held?.also { watchers += it }
        }
        previous?.demote()
        return true
    }

    fun release(session: GatewaySession) {
        val left = synchronized(this) {
            watchers -= session
            if (current !== session) return
            current = null
            // The mowing controller left: its watchers reconnect as ordinary pilots (one of them gets the place).
            if (session.controller) watchers.toList().also { watchers.clear() } else emptyList()
        }
        left.forEach { it.close() }
    }

    companion object {
        /** Wire text, unchanged: the pilot retries when a refusal contains "occupée" ([GatewayLink]). */
        const val BUSY = "Passerelle occupée par un autre pilote"
        /** Silence of the previous session, then its safety stop (two confirmed frames at most). */
        const val WAIT_MS = GatewayProtocol.SILENCE_MS + 6000
        /** Pilot phones watching a mowing at once. */
        const val MAX_WATCHERS = 3
    }
}
