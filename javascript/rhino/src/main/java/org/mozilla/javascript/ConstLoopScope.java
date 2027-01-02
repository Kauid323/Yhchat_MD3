/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */
package org.mozilla.javascript;

/** Lexical environment used only by const loop heads and iteration bindings. */
public final class ConstLoopScope extends LocalScope {
    private static final long serialVersionUID = 1L;

    public ConstLoopScope(VarScope parentScope, Object[] names) {
        super(parentScope);
        for (Object name : names) {
            super.defineConst((String) name, this);
        }
    }

    private void checkInitialized(String name) {
        var slot = getMap().query(name, 0);
        if (slot != null && (slot.getAttributes() & ScriptableObject.UNINITIALIZED_CONST) != 0) {
            throw ScriptRuntime.constructError(
                    "ReferenceError", "Cannot access '" + name + "' before initialization");
        }
    }

    @Override
    public Object get(String name, VarScope start) {
        checkInitialized(name);
        return super.get(name, start);
    }

    @Override
    public boolean putOwnProperty(String name, VarScope start, Object value, boolean isThrow) {
        if (isConst(name)) {
            checkInitialized(name);
            throw ScriptRuntime.typeError("Assignment to constant variable '" + name + "'");
        }
        return super.putOwnProperty(name, start, value, isThrow);
    }

    @Override
    public void putConst(String name, VarScope start, Object value) {
        var slot = getMap().query(name, 0);
        if (slot == null || !isConst(name)) {
            throw Kit.codeBug("Missing const loop binding: " + name);
        }
        if ((slot.getAttributes() & ScriptableObject.UNINITIALIZED_CONST) == 0) {
            throw ScriptRuntime.typeError("Assignment to constant variable '" + name + "'");
        }
        slot.value = value;
        slot.setAttributes(slot.getAttributes() & ~ScriptableObject.UNINITIALIZED_CONST);
    }
}
