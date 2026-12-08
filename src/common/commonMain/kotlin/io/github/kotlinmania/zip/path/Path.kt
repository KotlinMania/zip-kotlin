// port-lint: source path.rs
package io.github.kotlinmania.zip.path

// Path manipulation utilities

/**
 * Simplify a path by removing the prefix and parent directories and only return normal components
 */
public fun simplifiedComponents(input: Path): List<OsStr>? {
    val out = mutableListOf()
    for (component in input.components()) {
        when (component) {
            is Component.Prefix -> { return null }
            Component.RootDir -> { return null }
            Component.ParentDir -> {
                (out.removeLastOrNull() ?: return null)
            }
            is Component.Normal -> out.add(component.asOsStr())
            Component.CurDir -> Unit
        }
    }
    return out
}
