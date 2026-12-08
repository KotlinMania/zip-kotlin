// port-lint: source path.rs
package io.github.kotlinmania.zip.path

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.path.Component
import io.github.kotlinmania.rustlang.std.path.Path

// Path manipulation utilities

/**
 * Simplify a path by removing the prefix and parent directories and only return normal components
 */
public fun simplifiedComponents(input: Path): Vec<OsStr, Global>? {
    val out = Vec.new<OsStr>()
    for (component in input.components()) {
        when (component) {
            is Component.Prefix -> { return null }
            Component.RootDir -> { return null }
            Component.ParentDir -> {
                (out.pop() ?: return null)
            }
            is Component.Normal -> out.push(component.asOsStr())
            Component.CurDir -> Unit
        }
    }
    return out
}
