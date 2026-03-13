package com.fawcar.vulcan.model

import com.android.build.api.dsl.ApplicationProductFlavor
import com.fawcar.vulcan.utility.taggedError
import org.gradle.api.Action
import org.gradle.api.Named
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import javax.inject.Inject

abstract class VariantConfig @Inject constructor(
    private val objectFactory: ObjectFactory
) : Named, NamedModuleMapping {
    // 注入 extension
    internal lateinit var extension: VulcanConfigExtension

    // 用 MapProperty 存 flavorDimension -> flavor 的映射
    @get:Input
    abstract val flavorMenu: MapProperty<String, String>

    fun flavorMenu(action: FlavorMenuScope.() -> Unit) {
        val scope = objectFactory.newInstance(
            FlavorMenuScope::class.java, this, extension.flavorDimensions
        )
        scope.action()
    }

    @get:Input
    abstract val featuresMenu: SetProperty<Feature>

    fun featuresMenu(action: FeatureMenuScope.() -> Unit) {
        val scope = objectFactory.newInstance(
            FeatureMenuScope::class.java, this, extension.features
        )
        scope.action()
    }
    @get:Input
    @get:Optional
    abstract val flavorConfig: Property<Action<ApplicationProductFlavor>?>

    fun flavorConfig(action: Action<ApplicationProductFlavor>) {
        flavorConfig.set(action)
    }

    /**
     * 额外的源码集名称列表
     * 用于为 variant 添加额外的源码目录，实现代码共享
     * 例如: extraSourceSets.add("platform1") 将添加 src/platform1/java, src/platform1/res 等
     */
    @get:Input
    @get:Optional
    abstract val extraSourceSets: SetProperty<String>

    // 便捷方法，允许 DSL 风格配置
    fun extraSourceSets(vararg names: String) {
        extraSourceSets.addAll(*names)
    }
}


abstract class FlavorMenuScope @Inject constructor(
    private val variant: VariantConfig,
    private val dimensions: NamedDomainObjectContainer<FlavorDimensionConfig>
) {

    fun select(dimensionName: String, flavorName: String) {

        val dimension = dimensions.findByName(dimensionName)
            ?: error(taggedError("FlavorDimension '$dimensionName' not found"))

        val flavor = dimension.flavors.findByName(flavorName)
            ?: error(taggedError("Flavor '$flavorName' not found in dimension '$dimensionName'."))

        variant.flavorMenu.put(dimensionName, flavorName)
    }
}
abstract class FeatureMenuScope @Inject constructor(
    private val variant: VariantConfig,
    private val features: NamedDomainObjectContainer<Feature>
) {

    fun select(featureName: String) {

        val feature = features.findByName(featureName)
            ?: error(taggedError("Feature '$featureName' not found"))

        variant.featuresMenu.add(feature)
    }
}