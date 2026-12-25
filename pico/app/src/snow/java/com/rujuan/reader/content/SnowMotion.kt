package com.rujuan.reader.content

import android.content.res.AssetManager
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import java.io.DataInputStream
import kotlin.math.*

private class Track(val owner: Entity, val kind: Int, val name: String, val keys: FloatArray) {
    private val width = if (kind == 1) 5 else 4
    private var j = 0
    private var last = -1f
    fun apply(seconds: Float) {
        val t = seconds.coerceIn(keys[0], keys[keys.size - width])
        if (last == t) return
        last = t
        if (keys[j] > t) j = 0
        while (j+width < keys.size && keys[j+width] <= t) j += width
        val k = minOf(keys.size-width, j+width)
        val f = if (j==k) 0f else (t-keys[j])/(keys[k]-keys[j])
        fun v(d:Int) = keys[j+d]*(1-f) + keys[k+d]*f
        val pose = owner.transform
        when (kind) {
            0 -> pose.position = Vector3(v(1), v(2), v(3))
            1 -> {
                fun q(a: Int) = Quat(keys[a+1], keys[a+2], keys[a+3], keys[a+4])
                pose.setQuaternion(if (f==0f) q(j) else Quat.slerp(q(j),q(k),f))
            }
            2 -> {
                val visible = maxOf(v(1),v(2),v(3)) > .0001f
                owner.enabled = visible
                if (visible) pose.scaleVector = Vector3(v(1), v(2), v(3))
            }
        }
    }
}

internal const val PREFIX = "books/window-snow/"

internal class SnowMotion(assets: AssetManager, id: String, root: Entity, private val shotStart: Int? = null, private val revised: Boolean = false, private val polished: Boolean = false) {
    val parts = mutableMapOf<String,Entity>()
    private val players = mutableListOf<AnimationPlaybackController>()
    private val flakes = mutableListOf<Entity>()
    private val falling = mutableListOf<Entity>()
    private var pickedAt = -1
    private var envelope: Entity? = null
    var firstSnow = 0f
    val deviceHandoff = shotStart != null && id == "post-15"
    private val idForClip = id
    val windowMeeting = shotStart != null && id == "window-49"
    private val tracks: List<Track>
    private var frame = -1
    init {
        if (shotStart != null) {
            tracks = emptyList()
            if (id in setOf("window-10","window-40","window-49","post-15","post-0","seal-0")) {
                fun collect(e: Entity) {
                    val key = e.getName().orEmpty()
                    if (key == "S61_snow" || key == "SnowCrystal") {
                        e.enabled = !revised || key != "S61_snow"
                        parts[if (key=="SnowCrystal") "S46_snow" else key] = e
                    } else if (key.startsWith("Flurry_")) {
                        falling.add(e)
                    } else if (key == "DoorLetter") {
                        envelope = e
                        if (revised) e.transform.setEulerAngles(com.pico.spatial.core.math.EulerAngles(0f,0f,0f))
                    } else if (key.startsWith("WindowSnow_")) {
                        e.enabled = false
                        flakes.add(e)
                    } else e.getChildren().forEach(::collect)
                }
                collect(root)
            }
            root.playScene { controller ->
                controller.pause()
                players.add(controller)
            }
            Log.i(TAG,"SGS $id players=${players.size} duration=${players.firstOrNull()?.getDuration()}")
        } else {
            tracks = readTracks(assets, id, root)
            Log.i(TAG,"Motion $id tracks=${tracks.size} joints=${parts.size}")
            draw(0)
        }
    }
    private fun readTracks(assets: AssetManager, id: String, root: Entity): List<Track> {
        val nodes = mutableMapOf<String,Entity>()
        fun visit(entity: Entity) {
            val key = entity.getName().orEmpty()
            if (key.startsWith("RJ_")) nodes[key] = entity
            entity.getChildren().forEach(::visit)
        }
        visit(root)
        return DataInputStream(assets.open("$PREFIX$id.motion").buffered()).use { stream ->
            check(stream.readInt() == 12)
            List(stream.readInt()) {
                val key = "RJ_" + stream.readInt()
                val kind = stream.readInt()
                val name = stream.readUTF()
                val entity = checkNotNull(nodes[key]) { "Missing $key / $name on $id, got ${nodes.size}" }
                parts[name] = entity
                Track(entity,kind,name,FloatArray(stream.readInt()*(if (kind==1) 5 else 4)) { stream.readFloat() })
            }
        }
    }
    fun acknowledgeLetter() {
        if (polished) {
            if (pickedAt < 0) pickedAt = maxOf(frame, 950)
            return
        }
        if (revised) envelope?.transform?.setEulerAngles(com.pico.spatial.core.math.EulerAngles(-6f,0f,0f))
    }
    fun stop() {
        for (p in players) if (p.valid) p.stop()
        players.clear()
    }
    fun drift(seconds: Float) {
        for ((i,band) in flakes.withIndex()) {
            val age = seconds - i*.18f
            band.enabled = age >= 0f
            if (age < 0f) continue
            val t = (age/(3.4f+i*.22f))%1f
            band.transform.position = Vector3(.025f*sin(age+i),.45f-.89f*t,0f)
            band.enabled = t > .02f && t < .98f
        }
    }
    fun draw(ms: Int) {
        if (shotStart != null) {
            if (frame == ms) return
            frame = ms
            val seconds = (ms - shotStart).coerceAtLeast(0) * .001f
            for (p in players) if (p.valid) {
                val duration = p.getDuration()
                if (duration > .001f) p.setTime(if (deviceHandoff || revised && idForClip != "cloud-0") minOf(seconds,duration-.001f) else seconds % duration)
            }
            // A row now moves down continuously, without interpolating the
            // wrap back to the top or scaling about the room origin.
            for ((i,row) in falling.withIndex()) {
                val age = if (revised) seconds - firstSnow - i*.18f else seconds
                if (age < 0f) { row.enabled = false; continue }
                val t = (age/(3.4f+.13f*i) + if (revised) 0f else .2f*i) % 1f
                row.enabled = t > .015f && t < .985f
                row.transform.position = Vector3(.016f*sin(seconds+i), .62f-1.18f*t, 0f)
            }
            envelope?.let {
                val u = ((seconds-.65f)/2.7f).coerceIn(0f,1f)
                val f = u*u*(3f-2f*u)
                it.enabled = u > 0f
                val x = -.473f+.614f*f
                val z = -.154f+.311f*f
                if (polished && pickedAt >= 0) {
                    // Keep the back corner fixed on the mat while the near
                    // corner lifts. The scan's origin is far above the floor.
                    val age = (ms-pickedAt)*.001f
                    val tilt = letterTilt(age)
                    val a = tilt*PI.toFloat()/180f
                    val y0 = -.52148f
                    val z0 = .64227f
                    it.transform.setEulerAngles(com.pico.spatial.core.math.EulerAngles(tilt,0f,0f))
                    it.transform.position = Vector3(x, y0*(1-cos(a))+z0*sin(a),
                        z+z0*(1-cos(a))-y0*sin(a))
                } else it.transform.position = Vector3(x,0f,z)
            }
            return
        }
        val tick = (ms * 12 + 500) / 1000
        if (tick == frame) return
        frame = tick
        val t = tick / 12f
        for (track in tracks) track.apply(t)
    }
}
