package com.example.shapes

/**
 * Factory and cache manager for generating 3D target point clouds for all supported shapes.
 */
class ShapeRegistry {
    private var cachedText: String = "NEURO"
    private var cachedTextCloud: ShapeCloud? = null
    private val cache = mutableMapOf<ShapeType, ShapeCloud>()

    fun getOrGenerate(
        shapeType: ShapeType,
        pointCount: Int,
        customText: String = cachedText
    ): ShapeCloud {
        if (shapeType == ShapeType.TEXT_3D) {
            val normalized = customText.trim().ifEmpty { "NEURO" }
            val existing = cachedTextCloud
            if (existing != null && existing.pointCount == pointCount && cachedText == normalized) {
                return existing
            }
            cachedText = normalized
            return TextPointCloudGenerator(normalized).generate(pointCount).also {
                cachedTextCloud = it
            }
        }

        val existing = cache[shapeType]
        if (existing != null && existing.pointCount == pointCount) {
            return existing
        }

        val generator: ShapeGenerator = when (shapeType) {
            ShapeType.BRAIN -> BrainShapeGenerator()
            ShapeType.SPHERE -> SphereGenerator()
            ShapeType.TORUS -> TorusGenerator()
            ShapeType.DNA_HELIX -> DnaHelixGenerator()
            ShapeType.HUMAN_FACE -> HumanFaceGenerator()
            ShapeType.SPIRAL -> SpiralGenerator()
            ShapeType.GALAXY -> GalaxyGenerator()
            ShapeType.TEXT_3D -> TextPointCloudGenerator(customText)
        }

        return generator.generate(pointCount).also {
            cache[shapeType] = it
        }
    }
}
