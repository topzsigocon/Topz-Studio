package com.topz.studio.vector

/**
 * Hand-over between the painting workspace and the vector editor when a vector layer is edited.
 * The editor changes [doc] in place; the workspace compares it with [beforeJson] when it comes back.
 * (In-process only: if Android ends the app while the editor is open, the last autosave is restored.)
 */
object VectorBridge {
    @Volatile var doc: Doc? = null
    @Volatile var beforeJson: String = ""
    @Volatile var layer: Any? = null
    /** Position of the layer in the painting, so the edit can be put back after the app was restarted by the system. */
    @Volatile var layerIndex: Int = -1
    /** Cache file (in filesDir) where the editor keeps a copy while it is not in front. */
    const val FILE = "vec_layer_pending.json"

    fun clear() { doc = null; beforeJson = ""; layer = null; layerIndex = -1 }
}
