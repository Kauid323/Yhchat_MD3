package org.mozilla.javascript;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class ModernScriptTest {
    private String run(String source, String result) {
        try (Context cx = Context.enter()) {
            cx.setLanguageVersion(Context.VERSION_ES6);
            cx.setInterpretedMode(true);
            var scope = cx.initSafeStandardObjects();
            cx.evaluateString(scope, source, "fixture.js", 1, null);
            cx.processMicrotasks();
            return Context.toString(cx.evaluateString(scope, result, "result.js", 1, null));
        }
    }

    @Test
    public void turbopackAwaitsInUnaryAndLogicalExpressions() {
        assertEquals("4,6,0,true", run("""
                var result, calls = 0;
                async function load(i) { if (i.length) return void await Promise.all(i); }
                async function compute() {
                    let b = {revealAfter: Promise.resolve(4)};
                    let x = null !== b.revealAfter && await b.revealAfter;
                    let y = false || await (Promise.resolve(6));
                    true || await ++calls;
                    false && await ++calls;
                    let z = await load([Promise.resolve(1)]);
                    result = [x, y, calls, z === undefined].join(',');
                }
                compute();
                """, "result"));
    }

    @Test
    public void awaitBindsBeforeAdditionAndConditional() {
        assertEquals("7,9,8", run("""
                var result;
                async function f() {
                    let x = await Promise.resolve(3) + 4;
                    let y = (await Promise.resolve(3)) ** 2;
                    let z = await Promise.resolve(false) ? 7 : 8;
                    result = [x,y,z].join(',');
                }
                f();
                """, "result"));
    }

    @Test
    public void awaitContextAndExponentiation() {
        assertEquals("5", run("function f(await) { return await + 1; }", "f(4)"));
        assertThrows(EvaluatorException.class,
                () -> run("async function f() { return await x ** 2; }", "0"));
        assertThrows(EvaluatorException.class,
                () -> run("async function f(x = await 1) {}", "0"));
    }

    @Test
    public void asyncDeclarationsEndBeforeFollowingExpressionStatements() {
        for (String suffix : new String[] {"(false)&&missing.value;", "[1].push(2);",
                "`text`;", "+1;", "-1;", "/x/.test('x');"}) {
            assertEquals(suffix, "0,function", run(
                    "var calls=0;async function f(){calls++}" + suffix,
                    "[calls,typeof f].join(',')"));
        }
        assertEquals("function,0", run("""
                var result=(function(){
                  'use strict';
                  var calls=0,kind=typeof f;
                  async /* comment */ function f(){calls++}(false)&&missing.value;
                  return [kind,calls].join(',');
                })();
                """, "result"));
    }

    @Test
    public void asyncLookaheadPreservesNamesArrowsExpressionsAndLineBreaks() {
        assertEquals("5,4,2,8,6,7", run("""
                var async=3, values=[], f;
                async + 2;
                values.push(async + 2);
                async++;
                values.push(async);
                async: { values.push(2); break async; }
                async x => x + 1;
                async (x) => x + 1;
                (async function named(){return 6})().then(x=>values.push(x));
                f=async x=>x+1; f(6).then(x=>values.push(x));
                async /* multiline
                */ function ordinary(){return 8}(values.push(ordinary()));
                """, "values.join(',')"));
        assertThrows(EvaluatorException.class, () -> run("async function(){}", "0"));
    }

    @Test
    public void nextRouterContextIsAssignedOnceAtDefinition() {
        assertEquals("true,1", run("""
                var d = {AppRouterContext:{}}, count = 0;
                class Component {}
                class Router extends Component {
                    static { this.contextType = d.AppRouterContext; count++; }
                    constructor() { super(); }
                }
                new Router(); new Router();
                """, "[Router.contextType === d.AppRouterContext, count].join(',')"));
    }

    @Test
    public void blocksObserveFieldOrderClassNameAndPrivateState() {
        assertEquals("1,2,3,4,outer,true", run("""
                var log = [], local = 'outer';
                var C = class Named {
                    static first = log.push(1);
                    static { var local = 2; log.push(local); this.self = Named; }
                    static ['middle'] = log.push(this.first + 2);
                    static #last = 4;
                    static { var local = this.#last; log.push(local); }
                };
                """, "log.concat([local, C.self === C]).join(',')"));
    }

    @Test
    public void staticBlocksAllowNestedFunctionsAndRejectInvalidStatements() {
        assertEquals("42", run("""
                class Parent { static value() { return 41; } }
                class Child extends Parent {
                    static { function add(v) { return v + 1; } this.n = add(super.value()); }
                }
                """, "Child.n"));
        for (String code : new String[] {"return;", "await 1;", "arguments;", "break;"}) {
            assertThrows(code, EvaluatorException.class,
                    () -> run("class Invalid { static { " + code + " } }", "0"));
        }
    }
}
