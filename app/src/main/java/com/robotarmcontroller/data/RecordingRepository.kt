package com.robotarmcontroller.app.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.robotarmcontroller.app.bluetooth.RecordingManager.ServoFrame

/**
 * Penyimpanan rekaman gerakan ke Cloud Firestore.
 *
 * Struktur koleksi:
 *   recordings/{autoId}
 *     name: String
 *     createdAt: Timestamp (server)
 *     frameCount: Int
 *     durationMs: Long
 *     frames: List<Map<String, Long/Int>>   // [{t, base, shoulder, elbow, gripper}, ...]
 *
 * Model "satu dokumen per rekaman" ini dipilih dibanding Realtime Database supaya nanti
 * gampang query & urutkan daftar rekaman (mis. `orderBy("createdAt")`), dan tiap rekaman
 * jelas batasnya sebagai satu unit data.
 */
object RecordingRepository {

    private const val COLLECTION = "recordings"

    private val db: FirebaseFirestore
        get() = FirebaseFirestore.getInstance()

    /** Simpan rekaman baru. [onResult] dipanggil di main thread: (berhasil, idDokumen atau pesan error). */
    fun save(name: String, frames: List<ServoFrame>, onResult: (success: Boolean, idOrError: String?) -> Unit) {
        if (frames.isEmpty()) {
            onResult(false, "Tidak ada frame untuk disimpan")
            return
        }

        val frameMaps = frames.map { frame ->
            hashMapOf(
                "t" to frame.tMs,
                "base" to frame.base,
                "shoulder" to frame.shoulder,
                "elbow" to frame.elbow,
                "gripper" to frame.gripper
            )
        }

        val data = hashMapOf(
            "name" to name,
            "createdAt" to FieldValue.serverTimestamp(),
            "frameCount" to frames.size,
            "durationMs" to (frames.lastOrNull()?.tMs ?: 0L),
            "frames" to frameMaps
        )

        db.collection(COLLECTION)
            .add(data)
            .addOnSuccessListener { doc -> onResult(true, doc.id) }
            .addOnFailureListener { e -> onResult(false, e.message ?: "Gagal menyimpan ke Firebase") }
    }

    /** Ambil daftar rekaman tersimpan, terbaru dulu. Dipakai nanti oleh layar daftar rekaman. */
    fun listRecordings(onResult: (success: Boolean, items: List<RecordingSummary>, error: String?) -> Unit) {
        db.collection(COLLECTION)
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { snapshot ->
                val items = snapshot.documents.map { doc ->
                    RecordingSummary(
                        id = doc.id,
                        name = doc.getString("name") ?: doc.id,
                        frameCount = (doc.getLong("frameCount") ?: 0L).toInt(),
                        durationMs = doc.getLong("durationMs") ?: 0L
                    )
                }
                onResult(true, items, null)
            }
            .addOnFailureListener { e ->
                onResult(false, emptyList(), e.message ?: "Gagal memuat daftar rekaman")
            }
    }

    /** Ambil frame lengkap satu rekaman berdasarkan id dokumen, untuk diputar ulang. */
    @Suppress("UNCHECKED_CAST")
    fun loadFrames(id: String, onResult: (success: Boolean, frames: List<ServoFrame>, error: String?) -> Unit) {
        db.collection(COLLECTION).document(id).get()
            .addOnSuccessListener { doc ->
                val rawFrames = doc.get("frames") as? List<Map<String, Any>>
                if (rawFrames == null) {
                    onResult(false, emptyList(), "Data frame tidak ditemukan")
                    return@addOnSuccessListener
                }
                val frames = rawFrames.map { map ->
                    ServoFrame(
                        tMs = (map["t"] as? Long) ?: 0L,
                        base = ((map["base"] as? Long) ?: 90L).toInt(),
                        shoulder = ((map["shoulder"] as? Long) ?: 90L).toInt(),
                        elbow = ((map["elbow"] as? Long) ?: 90L).toInt(),
                        gripper = ((map["gripper"] as? Long) ?: 45L).toInt()
                    )
                }
                onResult(true, frames, null)
            }
            .addOnFailureListener { e ->
                onResult(false, emptyList(), e.message ?: "Gagal memuat rekaman")
            }
    }
}

/** Ringkasan rekaman untuk ditampilkan di daftar (tanpa memuat semua frame). */
data class RecordingSummary(
    val id: String,
    val name: String,
    val frameCount: Int,
    val durationMs: Long
)
