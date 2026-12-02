package com.oddf0x.halynmotion

/** The rebuild deliberately ships a small, named scene collection. */
internal object StudioScenePolicy {
    const val DEFAULT = MinimalArchitectureRenderer.SCENE_INDEX
    private val ids = intArrayOf(PhotoWallpaperStore.SCENE_INDEX, DEFAULT,
        FluidMotionRenderer.FIRST, StarWindowRenderer.SCENE_INDEX)
    val names: Array<String> get() = arrayOf("My photo", "Graphite & light", "Soft Current", "Space")
    fun idAt(index: Int) = ids.getOrElse(index) { PhotoWallpaperStore.SCENE_INDEX }
    fun sanitize(value: Int) = if (value in ids) value else PhotoWallpaperStore.SCENE_INDEX
}
