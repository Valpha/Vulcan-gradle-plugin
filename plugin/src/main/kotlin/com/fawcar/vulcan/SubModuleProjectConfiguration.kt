package com.fawcar.vulcan

import com.android.build.api.dsl.ApplicationProductFlavor
import com.android.build.api.dsl.CommonExtension
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.gradle.BasePlugin
import com.fawcar.vulcan.model.VulcanConfigExtension
import com.fawcar.vulcan.utility.VULCAN_VARIANT_DIMENSION
import com.fawcar.vulcan.utility.VulcanAttr
import com.fawcar.vulcan.utility.log
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType

internal fun Project.configureSubModuleProjectVulcan() {
    this.displayName.log("setup")

    val vulcanConfig = getRootVulcanConfig()

    // add module to root vulcan config
    vulcanConfig.modules += this



    afterEvaluate {
        val vulcanConfig = getRootVulcanConfig()
        // Check if module is excluded
        val isExcluded = vulcanConfig.exclude.get().any { excludePath ->
            try {
                rootProject.project(excludePath) == this
            } catch (e: Exception) {
                false
            }
        }

        if (isExcluded) {
            "Module [$path] is excluded - skipping Vulcan configuration".log("exclude")
            return@afterEvaluate
        }

        plugins.withType<BasePlugin> {
            val androidComponent = extensions.getByType(AndroidComponentsExtension::class)

            if (vulcanConfig.flavorDimensions.any { it.targetModule.get() == this@configureSubModuleProjectVulcan }) {
                // Flavor dimension module, used to define flavor dimension and provide variants.
                disableUnusedVariants(androidComponent, vulcanConfig)
                setAttrProducerConfigurations(androidComponent, vulcanConfig)
            } else if (vulcanConfig.flavorDimensions.flatMap { it.flavors.map { it.targetModule.get() } }
                    .any { it == this@configureSubModuleProjectVulcan }) {
                // Flavor module, used to implement flavor dimensions. No need to config variant dimension.
            } else {
                // App / feature  etc. consumer modules
                configVariantDimensionConfigurations(androidComponent, vulcanConfig)
            }
        }
    }
}

private fun Project.configVariantDimensionConfigurations(
    androidComponent: AndroidComponentsExtension<*, *, *>,
    vulcanConfig: VulcanConfigExtension
) {
    androidComponent.finalizeDsl { extension ->
        "config $VULCAN_VARIANT_DIMENSION in module[${project.name}]".log("configVariants")
        extension as CommonExtension<*, *, *, *, *, *>
        with(extension) {
            flavorDimensions += VULCAN_VARIANT_DIMENSION
            productFlavors {
                vulcanConfig.variants.forEach { variant ->
                    create(variant.name) {
                        this.dimension = VULCAN_VARIANT_DIMENSION
                        if (this@configVariantDimensionConfigurations == variant.targetModule.get() && this is ApplicationProductFlavor) {
                            variant.flavorConfig.orNull?.execute(this)
                        }

                        if (variant.targetModule.get() == this@configVariantDimensionConfigurations) {
                            dependencies {
                                variant.featuresMenu.get().forEach { selectFeature ->
                                    add(
                                        "${variant.name}Implementation",
                                        selectFeature.targetModule.get()
                                    )
                                    "feature[${selectFeature.name}] added to module[${name}] at variant[${variant.name}]".log(
                                        "configVariants"
                                    )

                                }
                            }
                        }
                    }
                }
            }

            // 配置额外源码集
            vulcanConfig.variants.forEach { variant ->
//                // 只处理当前模块的 variant--->都要配置
//                if (variant.targetModule.get() != this@configVariantDimensionConfigurations) return@forEach

                val extraSourceSetNames = variant.extraSourceSets.orNull ?: emptySet()
                if (extraSourceSetNames.isNotEmpty()) {
                    val variantSourceSet = sourceSets.findByName(variant.name)
                    if (variantSourceSet != null) {
                        extraSourceSetNames.forEach { sourceSetName ->
                            // 直接添加源码目录
                            val baseDir = "src/$sourceSetName"
                            variantSourceSet.java.srcDir("$baseDir/java")
                            variantSourceSet.java.srcDir("$baseDir/kotlin")
                            variantSourceSet.res.srcDir("$baseDir/res")
                            variantSourceSet.assets.srcDir("$baseDir/assets")
                            variantSourceSet.jniLibs.srcDir("$baseDir/jniLibs")
                            variantSourceSet.aidl.srcDir("$baseDir/aidl")
                            variantSourceSet.renderscript.srcDir("$baseDir/rs")
                            variantSourceSet.shaders.srcDir("$baseDir/shaders")
                            variantSourceSet.mlModels.srcDir("$baseDir/ml")

                            "Configured extra source directories from [$sourceSetName] for variant [${variant.name}]".log(
                                "configureExtraSourceSets"
                            )
                        }
                    }
                }
            }
        }
    }

}


private fun Project.setAttrConsumerConfigurations(
    androidComponent: AndroidComponentsExtension<*, *, *>,
    vulcanConfig: VulcanConfigExtension
) {
    androidComponent.onVariants { variant ->
        // ======================
        // 1. Consumer 属性（作用于 app、feature 等）
        // ======================
        val chosenVariant = variant.productFlavors
            .find { it.first == VULCAN_VARIANT_DIMENSION }?.second
            ?.takeIf { it in vulcanConfig.variants.map { it.name } }
            ?: run {
                return@onVariants
            }

        // --- 给 compile / runtime classpath 添加 consumer 属性
        listOf(
            variant.compileConfiguration,
            variant.runtimeConfiguration
        ).forEach { cfg ->
            cfg.attributes.attribute(VulcanAttr, chosenVariant)
            "Added CONSUMER attr to ${cfg.name}".log("setAttrConsumerConfigurations")
        }
    }

}

private fun Project.setAttrProducerConfigurations(
    androidComponent: AndroidComponentsExtension<*, *, *>,
    vulcanConfig: VulcanConfigExtension
) {
    val tag = "configProducerModule"
    androidComponent.onVariants { variant ->
        val selectedVariant = vulcanConfig.variants.find { variantConfig ->
            val variantMenu = variantConfig.flavorMenu.get()
            variant.productFlavors.all { variantMenu.contains(it.first) && variantMenu[it.first] == it.second }
        } ?: run {
            return@onVariants
        }

        "Module [${name}] Variant [${variant.name}] configuration matched VariantConfig[${selectedVariant.name}].".log(
            tag
        )

        vulcanConfig.flavorDimensions.forEach { flavorDimensionConfig ->
            if (flavorDimensionConfig.targetModule.get() == this) {

                // 1. 找到 producer configurations
                val producerConfigurations = listOf(
                    "${variant.name}ApiElements",
                    "${variant.name}RuntimeElements"
                ).mapNotNull { name ->
                    configurations.findByName(name)
                }

                // 2. 给这些 configuration 附加你希望生产的 attribute
                producerConfigurations.forEach { config ->
                    config.attributes.attribute(VulcanAttr, selectedVariant.name)
                }
            }
        }
    }

}

private fun Project.disableUnusedVariants(
    androidComponent: AndroidComponentsExtension<*, *, *>,
    vulcanConfig: VulcanConfigExtension
) {
    val tag = "disableUnusedVariants"
    androidComponent.beforeVariants { variant ->
        if (vulcanConfig.variants.any { variantConfig ->
                val variantMenu = variantConfig.flavorMenu.get()
                variant.productFlavors.all { variantMenu.contains(it.first) && variantMenu[it.first] == it.second }
            }.not()) {
            variant.enable = false
            "Disabled variant [${variant.name}] in module[$name]".log(tag)
            return@beforeVariants
        }
    }

}

private fun Project.getRootVulcanConfig() =
    rootProject.extensions.getByType<VulcanConfigExtension>()

