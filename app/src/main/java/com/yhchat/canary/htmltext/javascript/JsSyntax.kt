package com.yhchat.canary.htmltext.javascript

/** Syntax tree for the explicitly supported JavaScript subset. */
internal sealed interface JsStmt {
    data class Block(val statements: List<JsStmt>) : JsStmt
    data class Variables(val kind: String, val declarations: List<Pair<String, JsExpr?>>) : JsStmt
    data class Expression(val expression: JsExpr) : JsStmt
    data class FunctionDeclaration(val name: String, val function: JsExpr.Function) : JsStmt
    data class If(val condition: JsExpr, val yes: JsStmt, val no: JsStmt?) : JsStmt
    data class While(val condition: JsExpr, val body: JsStmt) : JsStmt
    data class For(val initialize: JsStmt?, val condition: JsExpr?, val update: JsExpr?, val body: JsStmt) : JsStmt
    data class ForEach(val kind: String, val name: String, val iterable: JsExpr, val keys: Boolean, val body: JsStmt) : JsStmt
    data class Return(val value: JsExpr?) : JsStmt
    data class Throw(val value: JsExpr) : JsStmt
    data class Try(val body: Block, val catchName: String?, val catchBody: Block?, val finallyBody: Block?) : JsStmt
    data object Break : JsStmt
    data object Continue : JsStmt
    data object Empty : JsStmt
}

internal sealed interface JsExpr {
    data class Literal(val value: Any?) : JsExpr
    data class Identifier(val name: String) : JsExpr
    data class ArrayLiteral(val values: List<JsExpr?>) : JsExpr
    data class ObjectLiteral(val entries: List<Pair<String, JsExpr>>) : JsExpr
    data class Function(val name: String?, val parameters: List<String>, val body: JsStmt.Block, val arrow: Boolean = false) : JsExpr
    data class Member(val target: JsExpr, val key: JsExpr) : JsExpr
    data class Call(val target: JsExpr, val arguments: List<JsExpr>) : JsExpr
    data class Construct(val target: JsExpr, val arguments: List<JsExpr>) : JsExpr
    data class Unary(val operator: String, val value: JsExpr) : JsExpr
    data class Binary(val operator: String, val left: JsExpr, val right: JsExpr) : JsExpr
    data class Conditional(val condition: JsExpr, val yes: JsExpr, val no: JsExpr) : JsExpr
    data class Assign(val operator: String, val target: JsExpr, val value: JsExpr) : JsExpr
    data class Update(val operator: String, val target: JsExpr, val prefix: Boolean) : JsExpr
    data class Sequence(val values: List<JsExpr>) : JsExpr
}

internal class JsSyntaxException(message: String) : RuntimeException(message)
