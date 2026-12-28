package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Topic

/** Short, independently authored reference facts; never full lesson bodies or access grants. */
internal data class QuickReferenceEntry(
    val topicId: String, val lessonId: String, val title: String,
    val time: String?, val space: String?, val condition: String
)
internal data class QuickReferenceTopic(val topic: Topic, val entries: List<QuickReferenceEntry>)

internal val quickReferenceEntries: List<QuickReferenceEntry> = listOf(
    QuickReferenceEntry("introduction_ds", "lesson_introduction_ds_1", "Data structure", null, null, "Organizes data and defines supported operations; choose according to the workload."),
    QuickReferenceEntry("introduction_ds", "lesson_introduction_ds_2", "Choosing a structure", null, null, "Compare access, updates, memory and ordering requirements; no structure is best for every workload."),
    QuickReferenceEntry("arrays", "lesson_arrays_2", "Indexed access", "O(1)", "O(1)", "Valid index and random access; direct offset in contiguous storage."),
    QuickReferenceEntry("arrays", "lesson_arrays_3", "Traversal", "O(N)", "O(1)", "Visit every element; searching unsorted data may also require O(N) time."),
    QuickReferenceEntry("arrays", "lesson_arrays_4", "Insert / delete", "O(N)", "O(1)", "Worst case: shift subsequent elements in place; resizing may require allocation."),
    QuickReferenceEntry("arrays", "lesson_arrays_5", "Dynamic append", "O(1) amortized", "O(N) on resize", "Add to the end; grow the backing array when full. Geometric capacity growth; a resize can cost O(N)."),
    QuickReferenceEntry("arrays", "lesson_arrays_6", "Multidimensional indexing", "O(1) fixed dimensions", "O(1)", "Convert row, column and other indices into a storage location. Fixed number of dimensions, valid indices and known strides; layout depends on representation."),
    QuickReferenceEntry("linked_list", "lesson_linked_list_2", "Traversal / search", "O(N)", "O(1)", "Follow links sequentially; no constant-time arbitrary index access."),
    QuickReferenceEntry("linked_list", "lesson_linked_list_3", "Insert at head / known predecessor", "O(1)", "O(1)", "Link a new node into the chain. Given the required node reference; finding it can cost O(N)."),
    QuickReferenceEntry("linked_list", "lesson_linked_list_4", "Delete after known predecessor", "O(1)", "O(1)", "Bypass the node being removed by changing its predecessor’s link. Maintain head and tail as needed; searching for the predecessor can cost O(N)."),
    QuickReferenceEntry("linked_list", "lesson_linked_list_6", "Doubly linked list", "O(1) known-node removal", null, "Next and previous links; extra storage per node."),
    QuickReferenceEntry("linked_list", "lesson_linked_list_7", "Circular list", null, null, "Last node links back to the first; stop on return to the start, not null."),
    QuickReferenceEntry("stack", "lesson_stack_1", "LIFO", null, null, "Last in, first out; access through the top."),
    QuickReferenceEntry("stack", "lesson_stack_2", "Push / pop / peek", "O(1) fixed / linked", "O(1)", "Add, remove or inspect the top element. Linked or fixed-capacity implementation; dynamic-array push is amortized O(1)."),
    QuickReferenceEntry("stack", "lesson_stack_4", "Delimiter matching", "O(N)", "O(N)", "Push opening delimiters, pop matching pairs; reject unmatched delimiters."),
    QuickReferenceEntry("queues", "lesson_queues_1", "FIFO", null, null, "First in, first out; enqueue at rear, dequeue at front."),
    QuickReferenceEntry("queues", "lesson_queues_2", "Enqueue / dequeue / peek", "O(1) fixed / linked", "O(1)", "Add at the rear; remove or inspect the front. Linked queue with head and tail or circular array; resizing may cost O(N)."),
    QuickReferenceEntry("queues", "lesson_queues_4", "Circular buffer", "O(1)", "O(1)", "Wrap indices modulo capacity; distinguish full from empty."),
    QuickReferenceEntry("queues", "lesson_queues_5", "Deque", "O(1) fixed / linked", "O(1)", "Insert/remove at either end with suitable implementation; resizing may cost O(N)."),
    QuickReferenceEntry("hash_tables", "lesson_hash_tables_1", "Hash function / load factor", null, null, "Map keys to buckets; load factor = entries / buckets."),
    QuickReferenceEntry("hash_tables", "lesson_hash_tables_2", "Collision resolution", null, null, "Handle different keys that map to the same bucket. Separate chaining or open addressing; probing must preserve lookup invariants."),
    QuickReferenceEntry("hash_tables", "lesson_hash_tables_3", "Search / insert / delete", "Expected O(1); worst O(N)", null, "Good hash distribution and controlled load; resizing costs O(N)."),
    QuickReferenceEntry("hash_tables", "lesson_hash_tables_4", "Key stability", null, null, "Do not mutate fields used in hashing/equality while a key is stored."),
    QuickReferenceEntry("trees", "lesson_trees_1", "Tree properties", null, null, "Root, parent, child, leaf, depth and height; a nonempty tree with N nodes has N−1 edges."),
    QuickReferenceEntry("trees", "lesson_trees_2", "Binary search tree", null, null, "Smaller keys go left and larger keys go right of each node. Ordering invariant: left and right subtrees follow the comparison rule; handle duplicates consistently."),
    QuickReferenceEntry("trees", "lesson_trees_3", "Depth-first traversals", "O(N)", "O(H)", "Explore branches in depth; visit the node before, between or after its children. Preorder, inorder, postorder; recursion stack proportional to height H."),
    QuickReferenceEntry("trees", "lesson_trees_3", "Level-order traversal", "O(N)", "O(W)", "Visit nodes one level at a time, from the root outward. Queue; W is maximum width."),
    QuickReferenceEntry("trees", "lesson_trees_4", "BST search / insert / delete", "O(H)", null, "Use comparisons to find keys, insert or remove while preserving order. Balanced O(log N); skewed O(N). Iterative search needs O(1) auxiliary space."),
    QuickReferenceEntry("heap", "lesson_heap_1", "Peek root", "O(1)", "O(1)", "Complete binary tree with heap-order property; root is extreme, array is not fully sorted."),
    QuickReferenceEntry("heap", "lesson_heap_2", "Insert / sift up", "O(log N)", "O(1) iterative", "Append the new value and move it toward the root until heap order holds. Iterative sift; dynamic array resizing is separate."),
    QuickReferenceEntry("heap", "lesson_heap_3", "Extract root / sift down", "O(log N)", "O(1)", "Replace root with last element and restore heap order iteratively."),
    QuickReferenceEntry("heap", "lesson_heap_4", "Bottom-up build heap", "O(N)", "O(1)", "Sift down internal nodes in reverse order, iteratively."),
    QuickReferenceEntry("heap", "lesson_heap_5", "Heap sort", "O(N log N)", "O(1)", "Build a heap, then repeatedly move its root to the sorted end. In-place iterative implementation; generally unstable."),
    QuickReferenceEntry("graphs", "lesson_graphs_2", "Adjacency representations", null, null, "Store each vertex’s neighbors or a table of vertex-pair connections. List storage O(V+E); matrix O(V²); edge existence in matrix O(1)."),
    QuickReferenceEntry("graphs", "lesson_graphs_3", "Breadth-first search", "O(V+E)", "O(V)", "Visit vertices in layers of increasing distance from the start. Adjacency lists; queue; shortest paths by edge count in unweighted graphs."),
    QuickReferenceEntry("graphs", "lesson_graphs_4", "Depth-first search", "O(V+E)", "O(V)", "Follow one branch as far as possible before backtracking. Adjacency lists; recursion or stack; traversal is not a shortest-path guarantee."),
    QuickReferenceEntry("graphs", "lesson_graphs_5", "Components / cycles", "O(V+E)", "O(V)", "Adjacency lists; restart traversal for unvisited vertices; cycle rule depends on graph direction."),
    QuickReferenceEntry("graphs", "lesson_graphs_7", "Dijkstra", "O(V + E log(E+1))", "O(V+E)", "Choose the vertex with the smallest tentative distance and update paths through it. Non-negative weights; adjacency list and lazy duplicate-entry heap. Indexed heap: O((V+E) log(V+1)) time, O(V) auxiliary space."),
    QuickReferenceEntry("graphs", "lesson_graphs_8", "Topological sorting", "O(V+E)", "O(V)", "Order vertices so every directed edge goes from earlier to later. Directed acyclic graph; Kahn's algorithm or DFS."),
    QuickReferenceEntry("introduction_algo", "lesson_introduction_algo_1", "Algorithm", null, null, "Finite, unambiguous steps producing a result for valid input."),
    QuickReferenceEntry("introduction_algo", "lesson_introduction_algo_2", "Growth rates", null, null, "O(1), O(log N), O(N), O(N log N), O(N²); compare dominant growth as input increases."),
    QuickReferenceEntry("linear_search", "searching_2", "Linear Search", "O(N)", "O(1)", "Best O(1); no sorting required; sequential scan."),
    QuickReferenceEntry("linear_search", "searching_3", "Binary Search", "O(log N)", "O(1)", "Compare the middle element and discard the half that cannot contain the target. Best O(1); sorted input and efficient indexed access; iterative implementation."),
    QuickReferenceEntry("linear_search", "searching_4", "Choosing a search", null, null, "For repeated queries, sorting cost may be amortized; include preprocessing cost."),
    QuickReferenceEntry("sorting", "sorting_2", "Bubble Sort", "O(N²)", "O(1)", "Swap adjacent out-of-order elements until the array is sorted. Stable with strict swaps; best O(N) with early exit; in-place."),
    QuickReferenceEntry("sorting", "sorting_3", "Selection Sort", "O(N²)", "O(1)", "Find the smallest remaining element and place it next in the sorted prefix. Best O(N²); generally unstable; at most N−1 swaps."),
    QuickReferenceEntry("sorting", "sorting_4", "Insertion Sort", "O(N²)", "O(1)", "Insert each next element into the sorted prefix by shifting larger elements. Best O(N); stable with strict shifts; useful on nearly sorted data."),
    QuickReferenceEntry("sorting", "sorting_5", "Comparison criteria", null, null, "Compare best/worst time, auxiliary memory, stability and input characteristics."),
    QuickReferenceEntry("brute_force", "lesson_brute_force_1", "Exhaustive search", null, null, "Enumerate candidates and test each; cost depends on number of candidates and validation cost."),
    QuickReferenceEntry("brute_force", "lesson_brute_force_2", "Pair enumeration", "O(N²)", "O(1)", "Two nested loops over unordered pairs; no extra result storage counted."),
    QuickReferenceEntry("brute_force", "lesson_brute_force_3", "Naive string matching", "O((N−M+1)M)", "O(1)", "Try the pattern at each possible text position and compare characters. N text length, M pattern length, 1 ≤ M ≤ N; output storage excluded."),
    QuickReferenceEntry("iteration_recursion", "lesson_iteration_recursion_1", "Single pass", "O(N)", "O(1)", "Loop with N constant-work iterations."),
    QuickReferenceEntry("iteration_recursion", "lesson_iteration_recursion_2", "Nested loops", "O(NM)", "O(1)", "Independent N and M iterations with constant work; analyze actual bounds."),
    QuickReferenceEntry("iteration_recursion", "lesson_iteration_recursion_3", "Recursion", null, "O(D) stack", "Solve a problem by calling the same procedure on smaller subproblems. Base case and progress toward it; D maximum depth, constant-size frames."),
    QuickReferenceEntry("iteration_recursion", "lesson_iteration_recursion_4", "Iteration vs recursion", null, null, "Same computation can have different stack and constant-factor costs."),
    QuickReferenceEntry("divide_conquer", "lesson_divide_conquer_1", "Divide, conquer, combine", null, null, "Split a problem into smaller instances, solve them and combine their results. Analyze recurrence T(N)=aT(N/b)+f(N) when equal-sized subproblems apply."),
    QuickReferenceEntry("divide_conquer", "lesson_divide_conquer_2", "Recursive Binary Search", "O(log N)", "O(log N)", "Recursively search only the half that can contain the target. Sorted input, index ranges, recursion stack; best O(1)."),
    QuickReferenceEntry("divide_conquer", "lesson_divide_conquer_4", "Merge Sort", "O(N log N)", "O(N)", "Split into halves, sort each half recursively, then merge the sorted halves. Standard array implementation; stable when ties take left first."),
    QuickReferenceEntry("divide_conquer", "lesson_divide_conquer_5", "Quick Sort", "Worst O(N²)", "Worst O(N) stack", "Partition around a pivot, then recursively sort the resulting partitions. Expected O(N log N) with randomized pivots; expected O(log N) stack; in-place partition O(1) temporary space; unstable."),
    QuickReferenceEntry("divide_conquer", "lesson_divide_conquer_6", "Recurrence trade-offs", null, null, "Balanced partitioning can reduce depth; combination work and auxiliary buffers matter."),
    QuickReferenceEntry("greedy", "lesson_greedy_1", "Greedy choice", null, null, "A locally best choice must be justified by an optimality argument."),
    QuickReferenceEntry("greedy", "lesson_greedy_2", "Greedy coin change", null, null, "Largest-first is not optimal for all denominations; check the coin system."),
    QuickReferenceEntry("greedy", "lesson_greedy_3", "Activity selection", "O(N log N)", null, "Sort by finish time then scan O(N); maximize number of nonoverlapping unweighted activities."),
    QuickReferenceEntry("greedy", "lesson_greedy_4", "Fractional knapsack", "O(N log N)", null, "Sort by value/weight for positive weights; fractions allowed, unlike 0/1 knapsack."),
    QuickReferenceEntry("greedy", "lesson_greedy_5", "Counterexample", null, null, "Coins {4,3,1}, amount 6: greedy 4+1+1 vs optimal 3+3."),
    QuickReferenceEntry("backtracking", "lesson_backtracking_1", "Choose / explore / undo", null, "O(D) stack", "Restore state on return; D search depth, constant-size frames only."),
    QuickReferenceEntry("backtracking", "lesson_backtracking_2", "Permutations", "O(N·N!) output time", "O(N) recursion", "Generate all possible orderings by choosing an unused element at each step. Distinct elements, copying or printing each length-N solution; output storage excluded."),
    QuickReferenceEntry("backtracking", "lesson_backtracking_3", "Subsets", "O(N·2ᴺ) output time", "O(N) recursion", "Branch on including or excluding each element. Copying each subset; prune only when safe; output storage excluded."),
    QuickReferenceEntry("backtracking", "lesson_backtracking_4", "N-Queens", null, null, "Place N queens on an N×N board so no two attack each other. Reject same column and diagonals; search grows combinatorially, depends on representation and pruning."),
    QuickReferenceEntry("backtracking", "lesson_backtracking_5", "Grid pathfinding", null, null, "Explore possible routes through a grid toward a target cell. Check bounds, obstacles and visited state; undo when exploring alternative simple paths."),
    QuickReferenceEntry("dynamic_programming", "lesson_dynamic_programming_1", "Memoization", null, null, "Cache overlapping subproblems; count states and work per state, including recursion stack."),
    QuickReferenceEntry("dynamic_programming", "lesson_dynamic_programming_2", "Tabulation", null, null, "Solve subproblems iteratively in a bottom-up table. Compute dependencies first; rolling storage when only earlier states are needed."),
    QuickReferenceEntry("dynamic_programming", "lesson_dynamic_programming_3", "Coin Change", "O((W+1)(C+1))", "O(W+1)", "Find the minimum number of coins that make the target amount. W target, C denominations; positive coins, unbounded reuse, ascending amounts."),
    QuickReferenceEntry("dynamic_programming", "lesson_dynamic_programming_4", "Unique Paths", "O(RC)", "O(C) rolling / O(RC) full", "Count routes from the top-left to the bottom-right of a grid. R rows, C columns; moves right/down. Full table O(RC), rolling row O(C)."),
    QuickReferenceEntry("dynamic_programming", "lesson_dynamic_programming_5", "0/1 Knapsack", "O((N+1)(W+1))", "O(W+1)", "Maximize total value within capacity, taking each item at most once. N items, W integer capacity; 1D descending capacities prevent item reuse."),
    QuickReferenceEntry("dynamic_programming", "lesson_dynamic_programming_6", "Longest Common Subsequence", "O((M+1)(N+1))", "O((M+1)(N+1))", "Find the longest sequence shared in order, not necessarily contiguously. Full table supports reconstruction; length-only can use rolling rows."),
    QuickReferenceEntry("branch_bound", "lesson_branch_bound_1", "State-space search", null, null, "Optimization search; branch into candidates and retain a feasible incumbent."),
    QuickReferenceEntry("branch_bound", "lesson_branch_bound_2", "Bound and prune", null, null, "Skip branches whose best possible result cannot beat the incumbent. Minimize: prune if lower bound ≥ incumbent; maximize: prune if upper bound ≤ incumbent, when only one optimum is needed."),
    QuickReferenceEntry("branch_bound", "lesson_branch_bound_3", "Best-first search", null, null, "Expand the most promising live node next. Priority queue by bound; frontier size and search cost depend on the instance."),
    QuickReferenceEntry("branch_bound", "lesson_branch_bound_4", "0/1 Knapsack bound", null, null, "Fractional relaxation gives optimistic upper bound; incumbent remains an integer feasible solution. Worst-case search can be exponential.")
)

/** Never surface a link to a missing lesson, or to a lesson belonging to another topic. */
internal fun quickReferenceCatalog(topics: List<Topic>, lessons: List<Lesson>,
    entries: List<QuickReferenceEntry> = quickReferenceEntries): List<QuickReferenceTopic> {
    val lessonById = lessons.associateBy { it.id }
    val byTopic = entries.filter { lessonById[it.lessonId]?.topicId == it.topicId }.groupBy { it.topicId }
    return topics.distinctBy { it.id }.sortedWith(compareBy<Topic> { it.category.ordinal }.thenBy { it.order })
        .mapNotNull { topic -> byTopic[topic.id]?.takeIf { it.isNotEmpty() }?.let { QuickReferenceTopic(topic, it) } }
}
