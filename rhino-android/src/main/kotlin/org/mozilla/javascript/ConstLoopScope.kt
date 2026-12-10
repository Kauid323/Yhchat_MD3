/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */
package org.mozilla.javascript

/** Lexical environment used only by const loop heads and iteration bindings. */
class ConstLoopScope(parentScope: VarScope, names: Array<Any>) : LocalScope(parentScope) {
    init {
        for (name in names) {
            // Define uninitialized bindings without LocalScope's mutable putConst path.
            super.defineConst(name as String, this)
        }
    }

    private fun isUninitialized(name: String): Boolean {
        val slot = getMap().query(name, 0) ?: return false
        return slot.getAttributes() and ScriptableObject.UNINITIALIZED_CONST != 0
    }

    private fun checkInitialized(name: String) {
        if (isUninitialized(name)) {
            throw ScriptRuntime.constructError(
                "ReferenceError", "Cannot access '$name' before initialization"
            )
        }
    }

    override fun get(name: String, start: VarScope): Any? {
        checkInitialized(name)
        return super.get(name, start)
    }

    override fun putOwnProperty(
        name: String,
        start: VarScope,
        value: Any?,
        isThrow: Boolean
    ): Boolean {
        if (isConst(name)) {
            checkInitialized(name)
            throw ScriptRuntime.typeError("Assignment to constant variable '$name'")
        }
        return super.putOwnProperty(name, start, value, isThrow)
    }

    override fun putConst(name: String, start: VarScope, value: Any?) {
        val slot = getMap().query(name, 0)
        if (slot == null || !isConst(name)) {
            throw Kit.codeBug("Missing const loop binding: $name")
        }
        if (!isUninitialized(name)) {
            throw ScriptRuntime.typeError("Assignment to constant variable '$name'")
        }
        // InitializeBinding; ordinary writes cannot initialize a TDZ binding.
        slot.value = value
        slot.setAttributes(slot.getAttributes() and ScriptableObject.UNINITIALIZED_CONST.inv())
    }

    private companion object {
        private const val serialVersionUID: Long = 1L
    }
}
