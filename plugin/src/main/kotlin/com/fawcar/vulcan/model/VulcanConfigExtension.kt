package com.fawcar.vulcan.model

import com.fawcar.vulcan.utility.taggedError
import org.gradle.api.Project
import org.gradle.api.model.ObjectFactory
import org.gradle.kotlin.dsl.domainObjectContainer
import org.gradle.kotlin.dsl.newInstance
import javax.inject.Inject

open class VulcanConfigExtension @Inject constructor(objectFactory: ObjectFactory) {
    internal val modules: MutableSet<Project> = mutableSetOf()

    /**
     * Modules to exclude from Vulcan's variant/flavor configuration.
     * These modules will not participate in Vulcan's build setup.
     *
     * Example:
     * ```
     * vulcan {
     *     exclude.add(":common-base")
     *     exclude.addAll(listOf(":network-lib", ":legacy-module"))
     * }
     * ```
     */
    val exclude: MutableSet<String> = mutableSetOf()

    val flavorDimensions = objectFactory.domainObjectContainer(FlavorDimensionConfig::class)
    val variants = objectFactory.domainObjectContainer(VariantConfig::class) {
        objectFactory.newInstance<VariantConfig>(it)
            .apply { extension = this@VulcanConfigExtension }
    }

    val features = objectFactory.domainObjectContainer(Feature::class)
}

fun VulcanConfigExtension.findProjectByName(name: String): Project {
    return modules.find { it.name == name } ?: error(taggedError("moduleName(\"$name\") does not exist."))
}