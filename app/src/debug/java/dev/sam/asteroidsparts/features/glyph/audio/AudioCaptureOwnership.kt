package dev.sam.asteroidsparts.features.glyph.audio

/** Main-thread confined exclusive lease shared by the Activity and music service.
 * Failed native cleanup poisons the lease until process restart: opening another
 * native effect while release is uncertain would violate single ownership.
 */
internal class AudioCaptureOwnership {
    enum class Owner { DIAGNOSTICS, MUSIC }
    var owner: Owner? = null
        private set
    private var poisoned = false

    fun session(requester: Owner, factory: () -> AudioCaptureSession): AudioCaptureSession =
        object : AudioCaptureSession {
            private var delegate: AudioCaptureSession? = null
            private var leased = false
            private var closed = false

            override fun start(rateHz: Int, listener: AudioCaptureListener): AudioCaptureFormat {
                check(!closed && !leased)
                if (poisoned) throw AudioCaptureException("Capture cleanup uncertain; restart the app")
                if (owner != null) throw AudioCaptureException("Capture busy ($owner); stop the other audio diagnostic first")
                owner = requester
                leased = true
                val opened = factory()
                delegate = opened
                return opened.start(rateHz, listener)
            }

            override fun close() {
                if (closed) return
                closed = true
                if (!leased) return
                try { delegate?.close() }
                catch (error: RuntimeException) { poisoned = true; throw error }
                finally { delegate = null; owner = null; leased = false }
            }
        }

    companion object { val shared = AudioCaptureOwnership() }
}
