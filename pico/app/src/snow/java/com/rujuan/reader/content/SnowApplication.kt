package com.rujuan.reader.content

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.*
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.dsl.launch
import com.rujuan.reader.ReadingSession
import com.rujuan.reader.readerApp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

// Exclude knocks, the sliding envelope, delivery and other one-shot clips.
private val idleClips = setOf("roof-0", "roof-10", "roof-17", "sock-0", "sock-22",
    "post-29", "cloud-12", "cloud-35", "cloud-95", "cloud-105", "window-40", "window-49")

class SnowApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch { readerApp(this, ReadingSession(::SnowStory, "window-snow")) }
    }
}

internal class SnowStory(
    val reader: BookReader, val session: ReadingSession, val scope: CoroutineScope, context: Context
) : StoryPlayback {
    private val assets = context.assets
    private fun script(file: String) = assets.open("${PREFIX}narration/$file.json").bufferedReader().use { it.readText() }
    private val edition = if (assets.list("${PREFIX}narration")?.contains("edition.json") == true)
        JSONObject(script("edition")).optInt("version") else 0
    private val revised = edition >= 6
    private val branches = JSONObject(script("branches"))
    private val missing = JSONArray(script("missing")).let { entries ->
        List(entries.length()) { entries.getString(it) }.toSet()
    }
    private val prefs = context.getSharedPreferences("snow-letter",Context.MODE_PRIVATE)
    private val voice = reader.narration
    private val music = WindowMusic(assets, voice)
    private var resumed = true
    private var playing: Job? = null
    private var pageModel: Entity? = null
    private var villageLight: Entity? = null
    private var treeClock by mutableStateOf<SnowTimeline?>(null)
    private var treeGate by mutableStateOf<WaitFor?>(null)
    private var treeDone by mutableStateOf(false)
    private var face by mutableStateOf<LetterFace?>(null)
    private var letterPose: Pose? = null
    private var pending: WaitFor? = null
    private var earlyLetter by mutableStateOf(false)
    private var queuedTurn by mutableStateOf(false)
    private var noteReveal by mutableStateOf(0f)
    private var canPull by mutableStateOf(false)
    private var snowing by mutableStateOf(false)
    private var roomError by mutableStateOf(false)
    private val copy by lazy {
        LetterCopy.read(reader.pages.groupBy { it.spread }.mapValues { (_,pages) -> pages.flatMap { it.cues } })
    }
    private var waiting by mutableStateOf<WaitFor?>(null)
    private var paused by mutableStateOf(false)
    private var done by mutableStateOf(false)
    private var count by mutableIntStateOf(0)
    private var triedOutfit by mutableStateOf(false)
    private var lastPart by mutableStateOf("")
    private var mixing by mutableStateOf("")
    private var outfit by mutableStateOf(Outfit(finishes.mapValues { (part, options) ->
        prefs.getInt("style.$part",0).coerceIn(options.indices)
    }))
    private fun chooseOutfit(selected: Outfit) {
        if (sgs && edition >= 7 && page.id == "cloud-95" && !clock.reading) triedOutfit = true
        outfit = selected
        pageModel?.applyOutfit(selected)
        val edit = prefs.edit()
        for (key in finishes.keys) edit.putInt("style.$key",selected.selection(key))
        edit.apply()
    }
    private var crafted = "pine"
    private var knocks: Pair<Int,Int>? = null
    private var delivered = prefs.getString("snow","") ?: ""
    private fun rhythm(): List<Float> {
        val a = prefs.getInt("first",280)*.001f
        val b = prefs.getInt("second",740)*.001f
        val scale = if (revised) minOf(1f,4.45f/(a+b).coerceAtLeast(.1f)) else 1f
        return listOf(0f,a*scale,(a+b)*scale)
    }
    private val room = WinterRoom(reader)
    private val paper = PaperProps()
    private var load: Job? = null
    private lateinit var page: Page
    private lateinit var clock: SnowTimeline
    private lateinit var motion: SnowMotion
    private val sgs get() = page.path.startsWith("asset://${PREFIX}sgs/")
    private val light = reader.origin.child().apply {
        components.set(DirectionalLightComponent(Color4(1f,.83f,.67f,1f),840f,false))
        transform.setEulerAngles(EulerAngles(-32f,-24f,0f))
    }
    private val lamp = reader.spread.child().apply {
        components.set(PointLightComponent(Color4(1f,.77f,.55f,1f),44f,1.1f))
        transform.position = Vector3(-.26f,.37f,.31f)
    }
    private val edge = reader.spread.child().apply {
        components.set(PointLightComponent(Color4(.59f,.73f,1f,1f),32f,1.13f))
        transform.position = Vector3(.31f,.35f,.17f)
    }
    init {
        // Open the complete SGS edition with sound. The rehearsal still opens on captions.
        if (assets.list("${PREFIX}sgs").isNullOrEmpty()) voice.toggle()
        reader.spread.transform.position = Vector3(0f,-.105f,0f)
    }

    override fun resumed(value: Boolean) {
        resumed = value
        resumeAudio(value && !paused && !reader.adjusting)
    }
    private fun resumeAudio(active: Boolean) {
        voice.setResumed(active)
        music.resume(active)
    }
    override fun adjusting(value: Boolean) = resumeAudio(resumed && !paused && !value)
    override fun enter(page: Page, model: Entity) {
        this.page = page
        pageModel = model
        if (page.roomScale) {
            reader.stageMode(true)
            villageLight = model.child().apply {
                components.set(DirectionalLightComponent(Color4(1f,.91f,.81f,1f),735f,false))
                transform.setEulerAngles(EulerAngles(-31f,-24f,0f))
            }
        }
        if (page.spread == "cloud" || page.spread == "window") model.applyOutfit(outfit)
        motion = if (sgs) SnowMotion(assets,page.id,model,page.startMs,revised,edition >= 8) else SnowMotion(assets,page.spread,model)
        load = scope.launch {
            try {
                if (page.spread == "reply") {
                    if (page.startMs > 0) room.load()
                } else paper.load(reader.spread)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                roomError = page.spread == "reply"
                Log.e(TAG,"Extra scenery failed",e)
            }
        }
        start()
        if (sgs && page.id == "reply-0") showLetter(LetterFace.POSTCARD)
        else if (!sgs || page.spread == "reply") LetterFace.onEntry(page.id)?.let(::showLetter)
        // Turning by tapping the seal/word carries that single action to the
        // next shot. Skipping directly to it still waits for the reader.
        if (page.lastShot && (reader.onPaper || sgs && pending != null)) {
            val gate = pending
            pending = null
            if (clock.openLetter(gate)) {
                if (clock.snowing) snowing = true else if (!sgs) hideLetter()
            }
            waiting = clock.waiting
        }
    }
    private fun start() {
        playing?.cancel()
        paused = false
        done = false
        triedOutfit = false
        lastPart = ""
        mixing = ""
        count = 0
        waiting = null
        voice.stop()
        music.enter(page.id)
        resumeAudio(resumed && !reader.adjusting)
        clock = SnowTimeline(page.spread,page.startMs+page.seconds*1000,page.startMs,
                page.lastShot,page.cues.maxOfOrNull { it.end } ?: 0,
                singlePick = page.id == "window-49" && page.cues.none { it.sourceStart == 62370 },
                cut = if (sgs && revised) page.id else "", refined = sgs && edition >= 7,
                commonSpeechEndMs = page.cues.filterNot { it.branchOnly }.maxOfOrNull { it.end } ?: 0,
                polished = sgs && edition >= 8)
        if (clock.ms <= WaitFor.KNOCK.at && page.spread == "window") knocks = null
        val rhythm = rhythm()
        motion.firstSnow = firstTap(rhythm) + rhythm.last()
        motion.draw(if (clock.cut.isEmpty()) clock.poseMs else clock.sceneMs())
        paper.clear()
        playing = scope.launch {
            var last = withFrameNanos { it }
            var carry = 0L
            var elapsed = 0
            var afterKnock = 0
            while (isActive) {
                val now = withFrameNanos { it }
                val ns = (now-last).coerceIn(0,160_000_000L)+carry
                last = now
                carry = ns%1_000_000
                if (!resumed || paused || reader.adjusting || (session.immersive != null && !reader.onPaper)) continue
                val dt = (ns/1_000_000).toInt()
                music.update(dt)
                elapsed += dt
                // The village keeps moving while the visitor decides whether
                // to tour it. Its 60 s animation outlasts the spoken cue.
                if (page.roomScale) motion.draw(page.startMs + elapsed)
                // Legacy SGS clips loop independently of the narration clock.
                val loop = sgs && !revised && !reader.onPaper && page.id in idleClips
                if (loop) motion.draw(page.startMs + elapsed)
                if (sgs && (page.id == "window-40" || clock.knocked)) {
                    afterKnock += dt
                    motion.drift(afterKnock*.001f)
                }
                treeClock?.let {
                    it.advance(dt)
                    treeGate = it.waiting
                    treeDone = it.complete
                }
                if (snowing) room.draw(ns*1e-9f,treeClock ?: clock,checkNotNull(letterPose),delivered)
                if (!done) {
                    val before = clock.knocked
                    clock.advance(dt)
                    if (clock.polished && page.id == "cloud-35") mixing = mixingStep(clock.ms)
                    if (revised && !before && clock.knocked) music.play(WindowCue.KNOCK)
                    if (sgs && page.id == "reply-0") {
                        noteReveal = smooth((clock.ms - 4150) / 1800f)
                    }
                    if (waiting != clock.waiting) {
                        waiting = clock.waiting
                        waiting?.let { Log.i(TAG,"Waiting ${page.id} $it") }
                    }
                    if (!reader.onPaper && !page.roomScale) {
                        if (!loop) motion.draw(when {
                            clock.cut.isNotEmpty() -> clock.sceneMs()
                            sgs && page.id == "window-10" -> knockPose()
                            else -> clock.poseMs
                        })
                        paper.draw(clock,motion,crafted,delivered,rhythm)
                    }
                    line()
                    if (earlyLetter && waiting == WaitFor.LETTER && !reader.busy) {
                        earlyLetter = false
                        action(WaitFor.LETTER)
                    }
                    if (queuedTurn && !clock.reading && !reader.busy) {
                        queuedTurn = false
                        pressLetter()
                        return@launch
                    }
                    if (snowing && !clock.reading) canPull = true
                    if (clock.complete) {
                        done = true
                        voice.stop()
                        Log.i(TAG,"Finished ${clock.id}")
                    }
                }
            }
        }
    }

    // The glove travels only during a tap. A late click must never stretch
    // the sleeve or leave the hand pressed against the glass.
    private fun knockPose(): Int {
        val age = when {
            clock.taps.isEmpty() -> return page.startMs
            clock.taps.size < 3 -> clock.held - clock.taps.last()
            else -> clock.ms - 14400
        }
        return page.startMs + (age.coerceIn(0, 300) * 4000 / 300)
    }

    private fun recording(stem: String) =
        if (stem in missing) null else "${PREFIX}narration/$stem.wav"

    private fun line() {
        val c = page.cues.lastOrNull { clock.ms in it.start until it.end }
        if (c == null) {
            if (voice.cue != null) voice.stop()
            return
        }
        val key = c.extraId ?: "${page.spread}-${c.sourceStart}"
        val branch = clock.branchFor(key)
        if ((branch.isEmpty() && c.branchOnly) || (branch.isNotEmpty() && !branches.has(branch))) {
            if (voice.cue != null) voice.stop()
            return
        }
        val phrase = if (branch.isEmpty()) c else {
            // Older packages stored only the child's text for each response.
            val response = branches.optJSONObject(branch)
            if (response == null) c.copy(speaker = "孩子", text = branches.getString(branch))
            else c.copy(speaker = response.getString("speaker"), text = response.getString("text"))
        }
        if (phrase == voice.cue) return
        val stem = branch.ifBlank { key }
        voice.phrase(phrase, recording(stem), clock.ms-c.start, pcm = sgs)
    }

    private fun visit() {
        voice.stop()
        if (page.roomScale) pageModel?.enabled = false
        reader.stageMode(true)
        val visit = WorkshopVisit(voice.muted, reader, ::recording, outfit) { pattern, silent, selected ->
            if (voice.muted != silent) voice.toggle()
            session.immersive = null
            if (page.roomScale) pageModel?.enabled = true
            reader.stageMode(page.roomScale)
            chooseOutfit(selected)
            if (pattern != null) {
                crafted = pattern
                reader.go(reader.pages.indexOfFirst { it.spread == "window" })
            }
        }
        session.immersive = { WorkshopStage(visit) }
    }
    private fun action(gate: WaitFor, value: String = "") {
        if (reader.busy || reader.adjusting || gate != clock.waiting || session.immersive != null) return
        if (gate == WaitFor.VILLAGE && sgs && value == "watch") {
            reader.go(reader.index + 1)
            return
        }
        if (gate == WaitFor.VILLAGE && value != "watch") {
            visit()
            return
        }
        val picked = LetterFace.onPick(gate)
        if (picked == LetterFace.WISH) {
            showLetter(picked)
            return
        }
        if (!clock.accept(gate,value)) return
        if (picked != null) showLetter(picked)
        if (gate == WaitFor.KNOCK) {
            val taps = clock.taps
            count = taps.size
            if (count == 3) {
                knocks = (taps[1]-taps[0]) to (taps[2]-taps[1])
                if (!revised) music.play(WindowCue.KNOCK)
            }
        }
        if (gate == WaitFor.GIVE || gate == WaitFor.PICK && clock.singlePick) {
            delivered = clock.choice
            val edit = prefs.edit().putString("snow",delivered)
            knocks?.let { edit.putInt("first",it.first).putInt("second",it.second) }
            edit.apply()
        }
        waiting = clock.waiting
        Log.i(TAG,"Action $gate $value taps=$count")
    }

    override fun drag(from: Vector3, to: Vector3): Boolean {
        val gate = waiting ?: return false
        val p = reader.pointInSpread(from)
        val delta = reader.pointInSpread(to) - p
        val valid = when (gate) {
            WaitFor.ERASE -> abs(p.x)<.1f && abs(p.y-.08f)<.062f && abs(delta.x)>.016f
            WaitFor.SOCK -> abs(p.x)<.12f && delta.x<-.055f && delta.y>.038f
            WaitFor.GIVE -> abs(p.x)<.07f && delta.x<-.019f
            WaitFor.TURN -> abs(p.x)<.12f && (abs(delta.y)>.019f || delta.z>.02f)
            else -> false
        }
        if (valid) {
            if (gate == WaitFor.SOCK) {
                if (clock.accept(gate)) waiting = null
            } else action(gate)
        }
        return valid
    }
    override fun touch(position: Vector3) {
        val local = reader.pointInSpread(position)
        val p = EulerAngles(10f,0f,0f).toQuat().rotateVector(local - Vector3(0f,.162f,0f))
        val near = { x: Float, y: Float, a: Float, b: Float -> abs(p.x-x)<a && abs(p.y-y)<b }
        // Follow the rendered paper as it slides or lifts. These animated
        // joints are direct children of their picture, in the same space as p.
        fun hitsPaper(name: String, halfWidth: Float, halfHeight: Float): Boolean {
            if (sgs) return when (name) {
                "S48_invitation" -> near(-.045f,-.08f,.115f,.075f)
                "S52_wish" -> near(-.04f,-.078f,.125f,.076f)
                "S53_letter" -> near(.06f,0f,.112f,.108f)
                else -> near(0f,-.04f,.175f,.13f)
            }
            val joint = motion.parts[name] ?: return false
            val center = joint.transform.position
            return near(center.x, center.y, halfWidth, halfHeight)
        }
        if (waiting == null) {
            when {
                sgs && page.id in setOf("seal-14","reply-6") && near(0f,0f,.17f,.145f) ->
                    showLetter(checkNotNull(LetterFace.onEntry(page.id)))
                page.id == "seal-0" && clock.ms >= 3650 && hitsPaper("S48_invitation",.06f,.033f) ->
                    pickEarly(WaitFor.LETTER)
                page.id == "reply-0" && hitsPaper("S62_card",.15f,.115f) -> pickEarly(WaitFor.TURN)
                page.id == "post-29" && hitsPaper("S53_letter",.06f,.04f) -> showLetter(LetterFace.ADDRESS)
                page.id == "cloud-12" && hitsPaper("S52_wish",.094f,.055f) -> showLetter(LetterFace.WISH_OPEN)
                page.id == "cloud-35" && near(-.164f,-.069f,.05f,.041f) -> showLetter(LetterFace.WISH_OPEN)
            }
            return
        }
        val gate = waiting ?: return
        val accept = when (gate) {
            WaitFor.CAT -> near(-.135f,0f,.069f,.072f)
            WaitFor.LETTER -> near(-.05f,-.095f,.082f,.06f)
            WaitFor.REPLY -> { if (near(0f,-.035f,.066f,.052f)) action(gate,"touch"); false }
            WaitFor.PICK -> {
                val options = snowOptions(crafted)
                if (abs(p.y-SnowRow.y)<.05f && p.x in (SnowRow.x(0)-.025f)..(SnowRow.x(2)+.025f))
                    action(gate,options[SnowRow.index(p.x)])
                false
            }
            WaitFor.GIVE -> near(-.04f,-.028f,.057f,.057f)
            WaitFor.RECEIVE -> if (clock.cut == "post-15") near(SnowCatch.x,SnowCatch.y,.067f,.054f)
                else near(.062f,-.025f,.078f,.061f)
            else -> abs(p.x)<.24f && abs(p.y)<.18f
        }
        if (accept) action(gate)
    }

    private fun pickEarly(gate: WaitFor) {
        if (gate == WaitFor.LETTER && clock.reading) {
            earlyLetter = true
            motion.acknowledgeLetter()
            return
        }
        if (clock.ms < gate.at) clock.advance(gate.at - clock.ms)
        action(gate)
    }

    private fun showLetter(next: LetterFace) {
        face = next
        if (reader.onPaper) return
        val base = reader.volumeRoot.poseIn(checkNotNull(session.space))
        // Capture a room-space pose once, independent of head motion, page
        // animation, zoom, and the size of the text or the side instructions.
        letterPose = base.copy(position = base.position + base.orientation.rotateVector(Vector3(0f,0f,.27f)))
        reader.letterMode { LetterStage() }
        session.immersive = {
            letterPose?.let { TreeTarget(it, treeGate != null, ::pressLetter) }
        }
    }

    private fun hideLetter() {
        face = null
        letterPose = null
        pending = null
        session.immersive = null
        reader.letterMode(null)
    }

    private fun resolveLetter(gate: WaitFor) {
        if (!clock.accept(gate)) return
        waiting = null
        if (gate == WaitFor.WORD) snowing = true else hideLetter()
    }

    private fun pressLetter() {
        if (reader.busy || !reader.onPaper) return
        when (face) {
            LetterFace.WISH -> resolveLetter(WaitFor.SOCK)
            LetterFace.WISH_OPEN, LetterFace.ADDRESS -> hideLetter()
            LetterFace.POSTCARD -> {
                if (sgs && clock.reading) {
                    queuedTurn = true
                    return
                }
                if (sgs && !clock.turnPostcard()) return
                reader.go(reader.index + 1)
            }
            LetterFace.ENVELOPE -> reader.go(reader.index + 1)
            LetterFace.REPLY, LetterFace.INVITATION -> {
                if (roomError) { replay(); return }
                if (snowing) { if (canPull) pressTree(); return }
                val gate = if (face == LetterFace.REPLY) WaitFor.WORD else WaitFor.SEAL
                if (page.lastShot) resolveLetter(gate)
                else if (clock.reading) {
                    // A tap on the word or seal belongs to the following cut.
                    // Let the greeting or invitation finish, then carry it once.
                    queuedTurn = true
                } else {
                    pending = gate
                    reader.go(reader.index + 1)
                }
            }
            null -> Unit
        }
    }

    private fun pressTree() {
        if (treeDone) {
            room.hideTree()
            treeDone = false
            treeGate = null
            treeClock = null
        } else if (treeClock == null) {
            treeClock = pulledTree(room.releaseDrag())
        } else treeGate?.let {
            treeClock?.accept(it)
            treeGate = null
        }
    }

    @Composable private fun LetterStage() {
        val current = face ?: return
        val hint = when {
            roomError -> "重新载入房间"
            queuedTurn -> if (current == LetterFace.POSTCARD) "旁白结束后翻开" else "读完这封信后继续"
            snowing && !canPull -> ""
            treeDone -> "收回圣诞树"
            treeGate != null -> checkNotNull(treeGate).text
            treeClock != null -> "树枝正在展开…"
            snowing -> "从画里拖出圣诞树"
            current == LetterFace.REPLY -> "点「${copy.word}」"
            else -> current.hint
        }
        val cue = voice.cue?.takeIf { voice.muted || voice.failed || voice.captionOnly }
        // The adult's last line is also a substring of the child's card.
        // A printed sentence can't tell us who is speaking right now.
        FloatingLetter(current,copy,hint,cue,snowing,canPull,treeClock != null,
            voice.muted,::pressLetter,room::drag,::backToBook,::replay,voice::toggle,reader::closeCover,
            if (sgs && page.spread == "reply") "上一页" else "回到书页",
            if (sgs && page.id == "reply-0") noteReveal else null)
    }

    private fun backToBook() {
        if (reader.busy) return
        if (sgs && page.spread == "reply") {
            reader.go(reader.index - 1)
            return
        }
        val first = reader.pages.indexOfFirst { it.spread == page.spread }
        if (LetterFace.onEntry(page.id) != null) reader.go(first)
        else if (face in setOf(LetterFace.WISH_OPEN, LetterFace.WISH, LetterFace.ADDRESS))
            hideLetter()
        else replay()
    }

    override fun replay() {
        val model = pageModel ?: return
        leave()
        model.enabled = true
        enter(page,model)
    }
    override fun leave(next: Page?) {
        music.leave(next?.id)
        earlyLetter = false
        queuedTurn = false
        noteReveal = 0f
        canPull = false
        val continuing = reader.onPaper && next != null && LetterFace.canContinue(page.id,next.id)
        val keep = continuing && (!sgs || page.spread == "reply")
        val carryGate = if (continuing) pending else null
        if (::motion.isInitialized) motion.stop()
        villageLight?.destroy()
        villageLight = null
        stopScene(keep)
        paper.clear()
        if (!keep) {
            if (reader.onPaper) hideLetter()
            pending = carryGate
            reader.stageMode(false)
        }
        voice.stop()
        treeClock = null
        treeDone = false
        treeGate = null
        snowing = false
        pageModel = null
        waiting = null
        paused = false
        done = false
    }
    private fun stopScene(keep: Boolean = false) {
        playing?.cancel()
        load?.cancel()
        // Going back from the snowfall keeps the card anchored, but the
        // next reading must start without a frozen tree or snow particles.
        if (!keep || snowing) {
            room.clear()
            roomError = false
        }
        if (!keep) session.immersive = null
    }

    // The volume and toolbar may already have been detached by SpatialView.
    // The reader owns their subtree. Only release our jobs and stage entities.
    override fun dispose() {
        music.stop()
        stopScene()
    }

    @Composable private fun pauseButton() {
        Button(onClick={
            paused = !paused
            resumeAudio(!paused && resumed && !reader.adjusting)
        }) { Text(if (paused) "继续" else "暂停") }
    }

    @Composable override fun Controls() {
        val i = reader.index
        if (i < 0) {
            Button(onClick = { reader.open() }) { Text("翻开《一扇窗的雪》") }
            return
        }
        val gate = waiting
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
            when {
                earlyLetter -> { Text("旁白结束后捡起信封"); pauseButton() }
                gate == WaitFor.REPLY -> {
                    listOf("nod" to "点头","shake" to "摇头","touch" to "碰掌","" to "沉默").forEach { (key,label) ->
                        Button(onClick={ action(gate,key) }) { Text(label) }
                    }
                }
                gate == WaitFor.PICK -> {
                    Text(if (clock.singlePick) "选一片递给他" else "挑一片雪")
                    snowOptions(crafted).forEach { key ->
                        Button(onClick={ action(gate,key) }) { Text(cuts[key] ?: "我的纸样") }
                    }
                }
                gate == WaitFor.KNOCK && count == 3 -> Text("敲窗　3 / 3")
                gate != null -> {
                    Button(onClick={ action(gate) }) {
                        Text(when(gate) {
                            WaitFor.KNOCK -> "敲窗　$count / 3"
                            WaitFor.WORD -> "点「最喜欢的东西」"
                            else -> gate.text
                        })
                    }
                    if (gate == WaitFor.VILLAGE) Button(onClick={ action(gate,"watch") }) {
                        Text(if (sgs) "继续看绘本" else "看微缩演示")
                    }
                }
                sgs && page.id in setOf("seal-14", "reply-6") -> {
                    Button(onClick={ showLetter(checkNotNull(LetterFace.onEntry(page.id))) }) {
                        Text(if (page.id == "seal-14") "读邀请信" else "读感谢信")
                    }
                    if (done) Button(onClick={ reader.go(i+1) }) { Text("翻到下一页") }
                    else pauseButton()
                }
                page.id == "cloud-95" -> {
                    for ((part,colors) in finishes) {
                        Button(onClick = {
                            chooseOutfit(outfit.next(part))
                            if (clock.polished) lastPart = part
                        }) {
                            val mark = if (lastPart == part) "✓ " else ""
                            Text("$mark${clothes[part]} · ${colors[outfit.selection(part)]} ›")
                        }
                    }
                    if (done || triedOutfit) Button(onClick={ reader.go(i+1) }) { Text("翻到下一页") }
                    else pauseButton()
                }
                page.id == "cloud-12" -> {
                    Button(onClick={ showLetter(LetterFace.WISH_OPEN) }) { Text("读愿望信") }
                    if (done) Button(onClick={ reader.go(i+1) }) { Text("翻到下一页") }
                    else pauseButton()
                }
                done -> Button(onClick={ reader.go(i+1) }) { Text("翻到下一页") }
                else -> {
                    Text(mixing.ifEmpty { reader.pages[i].title },style=PicoTheme.typography.bodyMedium)
                    pauseButton()
                }
            }
        }
    }
}
