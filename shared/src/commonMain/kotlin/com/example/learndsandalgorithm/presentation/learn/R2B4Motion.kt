package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs
import kotlin.math.sqrt

internal enum class R2B4TreeMotion { DFS, SUCCESSOR }
internal data class B4TreeTeaching(val slots: List<String>, val copySource: VisualEntity? = null, val copyTarget: VisualEntity? = null)

/** Resolve actual tree links; a DFS return is never a straight jump between siblings. */
internal fun b4TreePath(tree: StructureSubScene, start: String, end: String): List<String> {
    val present = tree.entities.filter { it.presenceState == EntityPresenceState.PRESENT }.associateBy { it.visualKey }
    if (start !in present || end !in present) return emptyList()
    val pending = ArrayDeque<List<String>>()
    val seen = mutableSetOf(start)
    pending.add(listOf(start))
    while (pending.isNotEmpty()) {
        val path = pending.removeFirst()
        val last = path.last()
        if (last == end) return path.map { present.getValue(it).slotKey }
        tree.connections.forEach { edge ->
            val next = when (last) { edge.fromVisualKey -> edge.toVisualKey; edge.toVisualKey -> edge.fromVisualKey; else -> null }
            if (next != null && next in present && seen.add(next)) pending.add(path + next)
        }
    }
    return emptyList()
}

internal fun b4TreeTeaching(old: StructureSubScene?, current: StructureSubScene?, mode: R2B4TreeMotion?): B4TreeTeaching? {
    if (old == null || current == null || mode == null) return null
    val present = current.entities.filter { it.presenceState == EntityPresenceState.PRESENT }
    val root = present.singleOrNull { node -> current.connections.none { it.toVisualKey == node.visualKey } } ?: return null
    if (mode == R2B4TreeMotion.DFS) {
        val active = present.singleOrNull { it.visualState == EntityVisualState.ACTIVE } ?: return null
        val previous = old.entities.singleOrNull { it.visualState == EntityVisualState.ACTIVE } ?: root
        return B4TreeTeaching(b4TreePath(current, previous.visualKey, active.visualKey))
    }
    val successor = present.singleOrNull { it.badgeLabel == "Successor" } ?: return null
    val previousSuccessor = old.entities.singleOrNull { it.badgeLabel == "Successor" }
    if (previousSuccessor == null) return B4TreeTeaching(b4TreePath(current, root.visualKey, successor.visualKey))
    val changed = present.singleOrNull { entity -> old.entities.any { it.visualKey == entity.visualKey && it.dataValue != entity.dataValue } } ?: return null
    if (changed.dataValue != successor.dataValue || changed.visualKey == successor.visualKey) return null
    return B4TreeTeaching(b4TreePath(current, successor.visualKey, changed.visualKey), successor, changed)
}

internal fun b4PointAlong(points: List<Point2D>, fraction: Float): Point2D? {
    if (points.isEmpty()) return null
    if (points.size == 1 || fraction <= 0f) return points.first()
    if (fraction >= 1f) return points.last()
    fun length(a: Point2D, b: Point2D) = sqrt((a.x-b.x)*(a.x-b.x)+(a.y-b.y)*(a.y-b.y))
    val lengths = points.zipWithNext(::length)
    var remaining = lengths.sum() * fraction
    lengths.forEachIndexed { index, len ->
        if (len > 0f && remaining <= len) {
            val a = points[index]; val b = points[index+1]; val t = remaining / len
            return Point2D(a.x+(b.x-a.x)*t, a.y+(b.y-a.y)*t)
        }
        remaining -= len
    }
    return points.last()
}

/** Orthogonal paths for small moving VALUE tokens, not moving structural nodes.
 * Inflate stationary bounds by the token half-extent plus a safety margin.
 * Search only a finite rectilinear grid formed by obstacle boundaries. */
internal fun b4SafeRoute(start: Point2D, end: Point2D, domain: Rect2D, obstacles: List<Rect2D>, half: Float): List<Point2D> {
    val pad = half + 1f
    val left = domain.left + pad; val right = domain.right - pad
    val top = domain.top + pad; val bottom = domain.bottom - pad
    val blocks = obstacles.map { Rect2D(it.left-pad,it.top-pad,it.width+2*pad,it.height+2*pad) }
    fun valid(p: Point2D) = p.x in left..right && p.y in top..bottom && blocks.none { p.x > it.left && p.x < it.right && p.y > it.top && p.y < it.bottom }
    if (!valid(start) || !valid(end)) return emptyList()
    if (start == end) return listOf(start)
    val xs = (listOf(left,right,start.x,end.x)+blocks.flatMap { listOf(it.left,it.right) }).filter { it in left..right }.distinct().sorted()
    val ys = (listOf(top,bottom,start.y,end.y)+blocks.flatMap { listOf(it.top,it.bottom) }).filter { it in top..bottom }.distinct().sorted()
    val points = xs.flatMap { x -> ys.map { y -> Point2D(x,y) } }.filter(::valid)
    val source = points.indexOf(start); val target = points.indexOf(end)
    if (source < 0 || target < 0) return emptyList()
    fun clear(a: Point2D, b: Point2D): Boolean = when {
        a.x == b.x -> blocks.none { a.x > it.left && a.x < it.right && maxOf(a.y,b.y) > it.top && minOf(a.y,b.y) < it.bottom }
        a.y == b.y -> blocks.none { a.y > it.top && a.y < it.bottom && maxOf(a.x,b.x) > it.left && minOf(a.x,b.x) < it.right }
        else -> false
    }
    val distances = FloatArray(points.size) { Float.POSITIVE_INFINITY }; distances[source] = 0f
    val prev = IntArray(points.size) { -1 }; val done = BooleanArray(points.size)
    repeat(points.size) {
        val u = points.indices.filter { !done[it] }.minByOrNull { distances[it] } ?: return@repeat
        if (!distances[u].isFinite()) return emptyList()
        if (u == target) {
            val result = mutableListOf<Point2D>(); var k = target
            while (k >= 0) { result.add(points[k]); k = prev[k] }
            return result.asReversed()
        }
        done[u] = true
        val a = points[u]
        points.forEachIndexed { v,b -> if (!done[v] && clear(a,b)) {
            val d = distances[u] + abs(a.x-b.x)+abs(a.y-b.y)
            if (d < distances[v]) { distances[v] = d; prev[v] = u }
        } }
    }
    return emptyList()
}

internal data class B4ValueToken(val entity: VisualEntity, val center: Point2D, val alpha: Float = 1f)
internal data class B4ValuePlan(
    val first: VisualEntity, val second: VisualEntity?, val route1: List<Point2D>,
    val route2: List<Point2D>, val route3: List<Point2D> = emptyList(), val exitFades: Boolean = false, val twoPhase: Boolean = false
) {
    val movingIds: Set<String> get() = setOfNotNull(first.elementId, second?.elementId)
    fun tokens(fraction: Float): List<B4ValueToken> {
        val t = fraction.coerceIn(0f,1f)
        fun token(e: VisualEntity, path: List<Point2D>, f: Float, alpha: Float = 1f) = B4ValueToken(e, b4PointAlong(path,f)!!,alpha)
        val b = second ?: return listOf(token(first,route1,t))
        if (exitFades || twoPhase) return listOf(token(first,route1,(t*2).coerceAtMost(1f),if (exitFades) (1f-t*2).coerceAtLeast(0f) else 1f), token(b,route2,(t*2-1).coerceIn(0f,1f)))
        return listOf(
            if(t<1f/3f) token(first,route1,t*3) else token(first,route3,(t*3-2).coerceIn(0f,1f)),
            token(b,route2,(t*3-1).coerceIn(0f,1f)))
    }
}

/** A parking lane allows both exchanged identities to take nonintersecting routes.
 * Build only for opted-in Heap Sort; fallback to a snapshot if no safe lane exists. */
internal fun b4SwapPlan(old: List<VisualEntity>, current: List<VisualEntity>, bounds: Map<String,Rect2D>, domain: Rect2D, half: Float): B4ValuePlan? {
    val oldMap = old.associateBy { it.elementId }; val newMap = current.associateBy { it.elementId }
    val movers = old.filter { newMap[it.elementId]?.slotKey?.let { slot -> slot != it.slotKey } == true }
    val removed = old.filter { it.elementId !in newMap }
    val stationary = old.filter { it.elementId in newMap && newMap[it.elementId]?.slotKey == it.slotKey }.mapNotNull { bounds[it.slotKey] }
    if (movers.size == 1 && removed.size == 1) {
        val a = removed.single(); val b = movers.single()
        val aStart = bounds[a.slotKey]?.center ?: return null
        val bStart = bounds[b.slotKey]?.center ?: return null
        val bEnd = bounds[newMap.getValue(b.elementId).slotKey]?.center ?: return null
        val path = b4SafeRoute(bStart,bEnd,domain,stationary,half)
        if (path.isEmpty()) return null
        return B4ValuePlan(a,b,listOf(aStart),path,exitFades = true)
    }
    if (movers.size != 2 || removed.isNotEmpty() || oldMap.keys != newMap.keys) return null
    val a = movers[0]; val b = movers[1]
    if (newMap[a.elementId]?.slotKey != b.slotKey || newMap[b.elementId]?.slotKey != a.slotKey) return null
    val pa = bounds[a.slotKey]?.center ?: return null; val pb = bounds[b.slotKey]?.center ?: return null
    fun token(p: Point2D) = Rect2D(p.x-half,p.y-half,2*half,2*half)
    val pad = half+2f
    val holds = listOf(domain.left+pad,domain.right-pad,(pa.x+pb.x)/2,pa.x,pb.x).flatMap { x ->
        listOf(domain.top+pad,domain.bottom-pad,(pa.y+pb.y)/2).map { y -> Point2D(x,y) }
    }.distinct().sortedBy { abs(it.x-pa.x)+abs(it.y-pa.y) }
    for (hold in holds) {
        val r1 = b4SafeRoute(pa,hold,domain,stationary+token(pb),half)
        if (r1.isEmpty()) continue
        val r2 = b4SafeRoute(pb,pa,domain,stationary+token(hold),half)
        if (r2.isEmpty()) continue
        val r3 = b4SafeRoute(hold,pb,domain,stationary+token(pa),half)
        if (r3.isNotEmpty()) return B4ValuePlan(a,b,r1,r2,r3)
    }
    return null
}

internal fun b4HeapArrayDomain(layout: HeapSceneLayoutResult): Rect2D {
    val top = (layout.treeNodeBounds.values.maxOfOrNull { it.bottom } ?: 0f)+2f
    val bottom = layout.arrayCellBounds.values.maxOfOrNull { it.bottom } ?: top
    return Rect2D(0f,top,layout.requiredSceneWidth,(bottom-top).coerceAtLeast(0f))
}

internal fun b4HeapTreeDomain(layout: HeapSceneLayoutResult): Rect2D = Rect2D(0f,0f,layout.requiredSceneWidth,layout.arrayRegionBounds.top)

/** Saved minimum uses unused root-level space, or the vacated root for a singleton. */
internal fun b4SavedMinCenter(layout: HeapSceneLayoutResult, count: Int): Point2D? {
    val root = layout.treeNodeBounds["tree_slot:0"] ?: return null
    return if (count == 1) root.center else Point2D((root.left/2f).coerceAtLeast(14f),root.center.y)
}

/** The outgoing root is saved before the last element moves. The old array root
 * disappears in the array view; the saved token in the tree is the result. */
internal fun b4ExtractionTreePlan(old: List<VisualEntity>, current: List<VisualEntity>, layout: HeapSceneLayoutResult, half: Float): B4ValuePlan? {
    val removed = old.singleOrNull { o -> current.none { it.elementId == o.elementId } && o.slotKey == "tree_slot:0" } ?: return null
    val root = layout.treeNodeBounds[removed.slotKey]?.center ?: return null
    val saved = b4SavedMinCenter(layout,old.size) ?: return null
    val domain = b4HeapTreeDomain(layout)
    if (current.isEmpty()) return B4ValuePlan(removed,null,listOf(root),emptyList())
    val mover = old.singleOrNull { o -> current.any { it.elementId == o.elementId && it.slotKey == "tree_slot:0" } } ?: return null
    val start = layout.treeNodeBounds[mover.slotKey]?.center ?: return null
    val stationary = old.filter { it.elementId != mover.elementId && it.elementId != removed.elementId }.mapNotNull { layout.treeNodeBounds[it.slotKey] }
    val savedRect = Rect2D(saved.x-half,saved.y-half,2*half,2*half)
    val out = b4SafeRoute(root,saved,domain,stationary+listOfNotNull(layout.treeNodeBounds[mover.slotKey]),half)
    val incoming = b4SafeRoute(start,root,domain,stationary+savedRect,half)
    if (out.isEmpty() || incoming.isEmpty()) return null
    return B4ValuePlan(removed,mover,out,incoming,twoPhase = true)
}
