package com.rujuan.reader.content

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect

private fun Modifier.tappable(action: () -> Unit) = spatialHoverEffect().clickable(onClick = action)

@Composable
private fun WaxSeal(action: () -> Unit) {
    Box(Modifier.size(76.dp).background(berry,CircleShape).border(4.dp,Color(0xffca6253),CircleShape)
        .semantics { contentDescription = "按下红印" }.tappable(action), contentAlignment = Alignment.Center) {
        Ink("✦", 36, Color(0xffffd596))
    }
}

@Composable
private fun Envelope(face: LetterFace, action: () -> Unit) {
    val offer = face == LetterFace.ENVELOPE
    val mailed = face == LetterFace.POSTCARD
    LetterPaper(318, Modifier.tappable(action), if (mailed) "12.25" else "") {
        if (offer) Ink("极地工坊 · 夜班", 19, pineInk)
        val address = when (face) {
            LetterFace.ENVELOPE -> "四楼窗边的你  亲启"
            LetterFace.ADDRESS -> "圣诞老人的家"
            else -> "圣诞老人  收"
        }
        Ink(address,30,ink,Modifier.align(Alignment.Center))
        if (offer) Box(Modifier.align(Alignment.BottomCenter)) { WaxSeal(action) }
    }
}

@Composable
private fun Homecoming(reveal: Float, action: () -> Unit) {
    // The smaller note rises out of the original envelope during the last
    // clause. Keep the outer hit target and the letter's room pose stationary.
    Box(Modifier.size(510.dp,508.dp).tappable(action), contentAlignment = Alignment.Center) {
        Column(Modifier.offset(y = (26f - 158f * reveal).dp).size(412.dp,262.dp)
            .background(Color(0xfffffcf1), RoundedCornerShape(8.dp))
            .border(2.dp, pineInk, RoundedCornerShape(8.dp)).padding(26.dp)) {
            Ink("圣诞老人  收", 24, pineInk)
            Ink("✦     ✦     ✦", 21, berry, Modifier.padding(top=14.dp))
        }
        LetterPaper(318, Modifier.offset(y=55.dp)) {
            Ink("极地工坊 · 夜班", 19, pineInk)
            Ink("四楼窗边的你  亲启", 30, ink, Modifier.align(Alignment.Center))
            Box(Modifier.align(Alignment.BottomCenter)) { WaxSeal(action) }
        }
    }
}

@Composable
private fun Invitation(copy: LetterCopy, action: () -> Unit) {
    LetterPaper(630) {
        Ink("极 地 工 坊",22,pineInk)
        Column(Modifier.padding(top = 68.dp)) {
            Ink(copy.invitation, if (copy.invitation.length > 48) 22 else 25)
            Spacer(Modifier.height(38.dp))
            Ink(copy.finePrint, 19, blueInk)
        }
        Box(Modifier.align(Alignment.BottomCenter)) { WaxSeal(action) }
    }
}

@Composable
private fun FirSketch(pulled: Boolean, interactive: Boolean, waiting: Boolean, onDrag: (Float) -> Unit, onTap: () -> Unit) {
    val green = pineInk.copy(alpha = if (pulled) .24f else .95f)
    // A premature touch lights the drawn star without starting the room
    // sequence or consuming the first valid pull after the closing line.
    var attempts by remember(waiting) { mutableIntStateOf(0) }
    var glow by remember(waiting) { mutableStateOf(0f) }
    LaunchedEffect(waiting,attempts) {
        if (waiting && attempts > 0) {
            val start = withFrameNanos { it }
            do {
                val age = withFrameNanos { it-start } / 650000000f
                glow = 1f-smooth(age)
            } while (glow > 0f)
        }
    }
    val touch = if (waiting) Modifier
        .semantics { contentDescription = "听完旁白就能拉出圣诞树" }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                attempts++
            }
        }
    else if (!interactive) Modifier else Modifier
        .semantics { contentDescription = "从信里拉出圣诞树" }
        .pointerInput(Unit) {
            var offset = Offset.Zero
            detectDragGestures(onDragStart = { offset = Offset.Zero },
                onDragCancel = { onDrag(0f) },
                onDragEnd = {
                    if (offset.getDistance() >= 18.dp.toPx()) onTap() else onDrag(0f)
                }) { change, delta ->
                    change.consume()
                    offset += delta
                    onDrag((offset.getDistance() / 120.dp.toPx()).coerceIn(0f,1f))
                }
        }.tappable(onTap)
    Canvas(Modifier.size(144.dp,142.dp).then(touch)) {
        fun point(x:Float,y:Float) = Offset(size.width*x,size.height*y)
        fun line(a:Offset,b:Offset,width:Float,c:Color) = drawLine(c,a,b,width.dp.toPx(),StrokeCap.Round)
        line(point(.46f,.93f),point(.57f,.16f),5f,ink.copy(alpha = green.alpha))
        repeat(6) { i ->
            val x=.56f-i*.015f
            val y=.17f+i*.097f
            val radius=.081f+i*.054f
            line(point(x,y),point(x-radius,y+.155f),6f,green)
            line(point(x,y),point(x+radius,y+.13f),6f,green)
            drawCircle(berry.copy(alpha=green.alpha),4.dp.toPx(),point(x+radius*.67f,y+.109f))
        }
        line(point(.46f,.74f),point(.86f,.86f),5f,green)
        // Leave the last pencil stroke open, as on the child's classroom drawing.
        val tips = listOf(.57f to .014f,.594f to .075f,.665f to .075f,.61f to .12f,
            .63f to .186f,.57f to .146f,.51f to .186f,.53f to .12f,.475f to .075f,.546f to .075f)
        if (glow > 0f) {
            drawCircle(Color(0xffffbd37).copy(alpha=.20f*glow),20.dp.toPx(),point(.57f,.1f))
            drawCircle(Color(0xffffd75c).copy(alpha=.88f*glow),9.dp.toPx(),point(.57f,.1f))
        }
        val gold = Color(0xffcc851d).copy(alpha = green.alpha)
        tips.zipWithNext { a,b -> line(point(a.first,a.second),point(b.first,b.second),2.6f,gold) }
    }
}

@Composable
private fun Card(copy: LetterCopy, snowing: Boolean, canPull: Boolean, pulled: Boolean,
                 action: () -> Unit, drag: (Float) -> Unit) {
    LetterPaper(670) {
        Ink("圣 诞 贺 卡",20,pineInk)
        Column(Modifier.padding(top = 54.dp)) {
            val size = if (copy.intro.length + copy.ending.length > 72) 18 else 22
            Ink(copy.intro, size)
            Ink(copy.word, 36, if (snowing) blueInk else berry,
                Modifier.then(if (snowing) Modifier else Modifier.tappable(action)).padding(vertical=6.dp))
            Ink(copy.ending, size)
        }
        Ink("六岁的我", 21, ink, Modifier.align(Alignment.BottomStart).padding(bottom=22.dp))
        Box(Modifier.align(Alignment.BottomEnd)) {
            FirSketch(pulled, canPull && !pulled, snowing && !canPull && !pulled, drag, action)
        }
    }
}

@Composable
private fun Hint(text: String, onClick: () -> Unit) {
    Ink(text, 21, Color.White, Modifier.fillMaxWidth().background(Color(0xd22f3939), RoundedCornerShape(15.dp))
        .tappable(onClick).padding(horizontal=16.dp,vertical=12.dp))
}

/** Keep the letter fixed even as the speaking role, hints or menu change. */
@Composable
internal fun FloatingLetter(
    face: LetterFace, copy: LetterCopy, hint: String, caption: Cue?,
    snowing: Boolean, canPull: Boolean, pulled: Boolean, quiet: Boolean,
    action: () -> Unit, drag: (Float) -> Unit, back: () -> Unit, replay: () -> Unit,
    toggleVoice: () -> Unit, close: () -> Unit, backLabel: String = "回到书页", reveal: Float? = null
) {
    Box(Modifier.width(1144.dp), contentAlignment = Alignment.Center) {
        when (face) {
            LetterFace.POSTCARD -> if (reveal != null) Homecoming(reveal,action) else Envelope(face,action)
            LetterFace.ENVELOPE, LetterFace.WISH, LetterFace.ADDRESS -> Envelope(face,action)
            LetterFace.INVITATION -> Invitation(copy, action)
            LetterFace.REPLY -> Card(copy,snowing,canPull,pulled,action,drag)
            LetterFace.WISH_OPEN -> WishPaper(copy.wish,action)
        }
        Box(Modifier.align(Alignment.CenterStart)) {
            var more by remember(face) { mutableStateOf(false) }
            Column(Modifier.width(292.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                if (caption != null) Column(Modifier.fillMaxWidth()
                    .background(Color(0xed223333),RoundedCornerShape(15.dp)).padding(17.dp)) {
                        Ink(caption.speaker, 21, Color(0xffffd49a))
                        Ink(caption.text, 28, Color.White)
                }
                if (hint.isNotEmpty()) Hint(hint,action)
                if (more) {
                    Hint("重读",replay)
                    Hint(if (quiet) "开启朗读" else "静音",toggleVoice)
                    Hint(backLabel,back)
                    Hint("合书",close)
                }
                Hint(if (more) "收起" else "更多") { more = !more }
            }
        }
    }
}

/** Only the full-size fir extends beyond the reader into room space. */
@Composable
internal fun TreeTarget(pose: Pose, pressTree: Boolean, action: () -> Unit) {
    val root = remember { Entity() }
    val trunk = remember { root.child().apply {
        transform.position = Vector3(.863f,-.152f,-.488f)
        target(Vector3(.65f,1.58f,.65f))
    } }
    val context = LocalContext.current
    val currentAction by rememberUpdatedState(action)
    SideEffect { trunk.enabled = pressTree }
    DisposableEffect(root) { onDispose { root.destroy() } }
    SpatialView(
        modifier = Modifier.fillMaxSize().pointerInput(root) {
            var armed = false
            detectSpatialPointerEvent(context, targetedToEntity = TargetEntity.any()) { pointers ->
                val p = pointers.singleOrNull()
                if (p == null) armed = false
                else if (p.isDownEvent()) armed = p.targetedEntity == trunk
                else if (p.isUpEvent()) {
                    if (armed && trunk.enabledInHierarchy) currentAction()
                    armed = false
                }
                false
            }
        },
        initial = { content, _ ->
            content.addEntity(root)
            root.transform.setPosition(pose.position).setQuaternion(pose.orientation)
        }
    )
}
