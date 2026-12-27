# R5-B2 — Educational and access review

## R5-B2 — authorized content expansion candidate — 28 December 2026

Baseline: verified R5-B1 closure `c7a2e0be278f6ff2a911c7684102a6569851b198`. Owner delegated selection of the best B2 solution and authorized continuation. Add 60 general questions, mapped only to permanently free lessons in their own topic. Preserve all 446 existing question objects and their original order, 164 previous general entitlement entries, 94 lessons, 282 linked questions, all 83 visualizers and B1 screens/state. No production code change apart from the declarative question access catalog. The resulting catalog has 506 questions (224 general, 282 linked), 263 permanently accessible (152 general, 111 linked), 243 still restricted (72 general, 171 linked). Every one of the 19 topics now has exactly eight permanent-Free valid general questions; unrestricted pools retain all existing and new questions. DEVELOPMENT is unrestricted; counts above eight are expected in that profile. No change to billing, passes, XP/streak, history or access algorithms. See `docs/R5_B2_QUESTION_REVIEW.md` for the educational trace and matrix. Static reconstruction and review complete; fresh Android tests, packaged-device coverage and owner smoke check remain pending. REQ-005 remains B3; no future-version scope added.

| Topic ID | Free before | Added | Free after | Unrestricted after |
|---|---:|---:|---:|---:|
| introduction_ds | 8 | 0 | 8 | 8 |
| introduction_algo | 8 | 0 | 8 | 8 |
| arrays | 5 | 3 | 8 | 11 |
| linear_search | 8 | 0 | 8 | 8 |
| linked_list | 4 | 4 | 8 | 12 |
| sorting | 3 | 5 | 8 | 13 |
| stack | 5 | 3 | 8 | 11 |
| brute_force | 5 | 3 | 8 | 15 |
| queues | 4 | 4 | 8 | 12 |
| iteration_recursion | 5 | 3 | 8 | 11 |
| hash_tables | 5 | 3 | 8 | 11 |
| divide_conquer | 4 | 4 | 8 | 12 |
| trees | 4 | 4 | 8 | 12 |
| greedy | 4 | 4 | 8 | 16 |
| heap | 3 | 5 | 8 | 13 |
| backtracking | 4 | 4 | 8 | 12 |
| graphs | 5 | 3 | 8 | 15 |
| dynamic_programming | 4 | 4 | 8 | 12 |
| branch_bound | 4 | 4 | 8 | 12 |
| Total | 92 | 60 | 152 | 224 |

## Question-by-question review

Each question has four unique choices, one correct index, an explanation, a difficulty and a single permanent-Free prerequisite from the same topic. Correct positions are balanced (15 at each index). Existing questions were checked for exact duplicate statements and reviewed for redundant concepts; transfer tasks use new inputs or a different reasoning target.

### q_r5b2_arrays_01 — EASY

Source: `lesson_arrays_1.md`

A zero-based array of 4-byte integers starts at byte address 1000. What is the address of A[3]?

- A. 1012 **(correct)**
- B. 1003
- C. 1016
- D. 1008

Explanation: The offset is 3 × 4 = 12 bytes, so the address is 1000 + 12 = 1012.

### q_r5b2_arrays_02 — MEDIUM

Source: `lesson_arrays_2.md`

A dynamic array has size 4 and capacity 4. It doubles its capacity on growth. After appending one element, what are its size and capacity?

- A. Size 8, capacity 8
- B. Size 5, capacity 8 **(correct)**
- C. Size 5, capacity 5
- D. Size 4, capacity 8

Explanation: Growth allocates eight slots and copies four existing elements. Appending one more element increases the logical size to five.

### q_r5b2_arrays_03 — MEDIUM

Source: `lesson_arrays_3.md`

What sum does this loop produce?

```pseudocode
a = [3, 7, 2, 8]
sum = 0
for i from 0 to length(a) - 1 do
    sum = sum + a[i]
end for
print(sum)
```

- A. 12
- B. 17
- C. 20 **(correct)**
- D. 10

Explanation: The loop visits all four elements exactly once: 3 + 7 + 2 + 8 = 20.

### q_r5b2_linked_list_01 — EASY

Source: `lesson_linked_list_1.md`

Two singly linked-list nodes are allocated at unrelated memory addresses. What determines which node comes after the first?

- A. The higher memory address
- B. The smaller stored value
- C. The order in which the allocator reserved memory
- D. The first node’s next reference **(correct)**

Explanation: Logical order is defined by next references, not by physical placement or the stored data.

### q_r5b2_linked_list_02 — MEDIUM

Source: `lesson_linked_list_2.md`

In the list 6 → 2 → 9 → null, a search starts at head and tests each node until it finds 9. How many node values are compared?

- A. 3 **(correct)**
- B. 2
- C. 1
- D. 4

Explanation: The search compares 6, then 2, then 9. The null reference is not another data node.

### q_r5b2_linked_list_03 — MEDIUM

Source: `lesson_linked_list_2.md`

Starting at head in a null-terminated list with exactly three nodes, a position lookup follows next three times. What does it reach?

- A. The third node
- B. null **(correct)**
- C. The first node again
- D. A newly allocated node

Explanation: Head is already at index 0. Two links reach index 2; the third follows the final node’s null link, so index 3 is out of range.

### q_r5b2_linked_list_04 — MEDIUM

Source: `lesson_linked_list_2.md`

A singly linked list contains n nodes. An iterative traversal reads each node once without storing the visited values. What are its time and auxiliary space costs?

- A. O(1) time, O(n) space
- B. O(n) time, O(n) space
- C. O(n) time, O(1) space **(correct)**
- D. O(log n) time, O(1) space

Explanation: The current reference moves through n nodes. Only a fixed number of local references or counters are needed, regardless of list length.

### q_r5b2_stack_01 — MEDIUM

Source: `lesson_stack_1.md`

A stack receives A, B, C, D in that order. Two items are popped, E is pushed, and one more item is popped. Which items were removed, in order?

- A. A, B, E
- B. D, C, B
- C. C, D, E
- D. D, C, E **(correct)**

Explanation: LIFO removes D then C. After E is pushed, it becomes the new top and is removed next.

### q_r5b2_stack_02 — EASY

Source: `lesson_stack_2.md`

A stack has three elements. The program performs peek twice without any other operation. What is the stack size afterward?

- A. 3 **(correct)**
- B. 1
- C. 2
- D. 5

Explanation: Peek reads the top without removing or adding an element. Both calls leave the size unchanged.

### q_r5b2_stack_03 — MEDIUM

Source: `lesson_stack_1.md`

A stack starts empty. Can the following pop order occur if all four items A, B, C, D are pushed in that order before any pop: D, B, C, A?

- A. Yes, any order is possible
- B. No, C must be removed before B **(correct)**
- C. No, A must be removed first
- D. Yes, if peek is called before each pop

Explanation: After removing D, C is on top and B is below it. A stack cannot remove B first without first removing C.

### q_r5b2_queues_01 — MEDIUM

Source: `lesson_queues_1.md`

A queue starts with [A, B, C] from front to rear. Dequeue once, enqueue D, then dequeue twice. Which item remains?

- A. A
- B. B
- C. D **(correct)**
- D. C

Explanation: The first removal is A. D joins behind B and C; the next two removals are B and C, leaving D.

### q_r5b2_queues_02 — EASY

Source: `lesson_queues_2.md`

A queue has front 12 and rear 40, with 25 between them. The program reads the front, then enqueues 50. Which value will the next dequeue return?

- A. 25
- B. 40
- C. 50
- D. 12 **(correct)**

Explanation: Reading the front does not remove it. Enqueue adds 50 at the rear, so 12 remains first to be removed.

### q_r5b2_queues_03 — EASY

Source: `lesson_queues_1.md`

A service receives jobs J1, J2, J3 and uses a FIFO queue. J1 is removed for processing. If J4 arrives now, where is J4 placed?

- A. After J3 at the rear **(correct)**
- B. Before J2 at the front
- C. Between J2 and J3
- D. In the slot currently being processed by J1

Explanation: The queue contains waiting jobs J2 and J3. A new job joins behind all existing waiting jobs, regardless of which job is being processed.

### q_r5b2_queues_04 — EASY

Source: `lesson_queues_2.md`

An initially empty queue receives 5 enqueues and 3 successful dequeues. How many further successful dequeues are possible if no new items arrive?

- A. 3
- B. 2 **(correct)**
- C. 5
- D. 8

Explanation: Five insertions minus three removals leaves two elements. A third further removal would encounter an empty queue.

### q_r5b2_hash_tables_01 — MEDIUM

Source: `lesson_hash_tables_1.md`

A hash table has capacity 7 and uses bucket(k) = k mod 7 for positive integer keys. Which pair collides?

- A. 10 and 15
- B. 7 and 8
- C. 10 and 17 **(correct)**
- D. 13 and 15

Explanation: 10 mod 7 = 3 and 17 mod 7 = 3. Distinct keys can select the same bucket.

### q_r5b2_hash_tables_02 — MEDIUM

Source: `lesson_hash_tables_2.md`

In separate chaining, bucket 2 contains (A, 10), (B, 20), (C, 30) in that order. Looking up C in that bucket requires how many key comparisons?

- A. 1
- B. 2
- C. 4
- D. 3 **(correct)**

Explanation: The lookup checks A, B, then C. Hashing identifies the bucket, but a collision requires comparing the keys inside it.

### q_r5b2_hash_tables_03 — MEDIUM

Source: `lesson_hash_tables_2.md`

A linear-probing table has capacity 5. A new key hashes to index 4; slots 4 and 0 are occupied by different keys, and slot 1 is empty. Where is the key inserted?

- A. Index 1 **(correct)**
- B. Index 4
- C. Index 0
- D. Index 2

Explanation: Probing starts at 4 and wraps to 0, then reaches 1. The first empty slot terminates this insertion.

### q_r5b2_trees_01 — MEDIUM

Source: `lesson_trees_1.md`

A root R has children A and B. A has one child C, and C has one child D. With height measured in edges, what is the height of the tree?

- A. 2
- B. 3 **(correct)**
- C. 4
- D. 1

Explanation: The longest root-to-leaf path is R → A → C → D, which has three edges.

### q_r5b2_trees_02 — EASY

Source: `lesson_trees_1.md`

A tree contains a root R with children A and B. A has children C and D; B has no children. Which vertices are leaves?

- A. A, B
- B. R, C, D
- C. B, C, D **(correct)**
- D. C, D only

Explanation: A leaf has no children. B, C and D have none; R and A have children.

### q_r5b2_trees_03 — MEDIUM

Source: `lesson_trees_2.md`

A BST with distinct keys has root 20 and left child 10. Which candidate key cannot appear anywhere in the left subtree of 20?

- A. 15
- B. 5
- C. 19
- D. 25 **(correct)**

Explanation: All keys in the left subtree must be smaller than 20, not merely smaller than or larger than their immediate parent.

### q_r5b2_trees_04 — MEDIUM

Source: `lesson_trees_2.md`

An initially empty BST inserts distinct keys 8, 3, 10, 6 in that order. Where is 6 placed?

- A. Right child of 3 **(correct)**
- B. Left child of 3
- C. Left child of 10
- D. Right child of 10

Explanation: 6 is smaller than 8, so follow the left branch; it is larger than 3, so it becomes the right child of 3.

### q_r5b2_heap_01 — MEDIUM

Source: `lesson_heap_1.md`

Which array is a valid zero-based min-heap?

- A. [1, 7, 2, 4, 8]
- B. [1, 5, 2, 9, 6] **(correct)**
- C. [2, 3, 1, 8, 9]
- D. [1, 4, 5, 3, 6]

Explanation: In the first array every parent is at most its children: 1 ≤ 5,2 and 5 ≤ 9,6. The other arrays violate at least one parent-child relation.

### q_r5b2_heap_02 — MEDIUM

Source: `lesson_heap_1.md`

A zero-based heap occupies indices 0 through 10. Starting at index 10 and repeatedly following the parent formula, which indices are visited before reaching the root (including the root)?

- A. 5, 2, 0
- B. 9, 8, 0
- C. 4, 1, 0 **(correct)**
- D. 4, 2, 0

Explanation: Apply floor((i - 1) / 2) at each non-root index: 10 → 4 → 1 → 0.

### q_r5b2_heap_03 — MEDIUM

Source: `lesson_heap_1.md`

A binary heap occupies indices 0 through 7. Which children of the node at index 3 actually exist?

- A. Indices 7 and 8
- B. Only index 8
- C. Neither child
- D. Only index 7 **(correct)**

Explanation: The child formulas give 7 and 8. Only 7 is within the occupied range, so only the left child exists.

### q_r5b2_heap_04 — MEDIUM

Source: `lesson_heap_1.md`

A max-heap contains five distinct keys. Which statement about its minimum key is guaranteed?

- A. It must be at a leaf, but the leaf position is not fixed **(correct)**
- B. It must be at the root
- C. It must be at the last array index
- D. It must be a child of the root

Explanation: An internal node has at least one child with a smaller key. Therefore the minimum must be a leaf, but the heap property does not order different leaves.

### q_r5b2_heap_05 — MEDIUM

Source: `lesson_heap_1.md`

A nonempty binary min-heap is backed by an array with enough spare capacity for one more item. Which cost comparison is correct for n existing items?

- A. Both operations must scan all n elements
- B. Reading the minimum is O(1); restoring heap order after insertion is O(log n) worst case **(correct)**
- C. Reading the minimum is O(log n); inserting is always O(1)
- D. Reading the minimum requires sorting the array first

Explanation: The minimum is the root, available by direct index. An appended element may sift upward along a path of logarithmic height; spare capacity excludes resizing work.

### q_r5b2_graphs_01 — EASY

Source: `lesson_graphs_1.md`

A directed graph has edges A → B, C → B and B → D. What are the in-degree and out-degree of B?

- A. In-degree 1, out-degree 2
- B. In-degree 3, out-degree 0
- C. In-degree 2, out-degree 1 **(correct)**
- D. In-degree 0, out-degree 3

Explanation: Two edges enter B from A and C, and one leaves B toward D.

### q_r5b2_graphs_02 — MEDIUM

Source: `lesson_graphs_2.md`

An undirected simple graph has 6 vertices and 4 edges. How many neighbor entries appear in its adjacency lists, excluding the vertex headers?

- A. 4
- B. 6
- C. 36
- D. 8 **(correct)**

Explanation: Each undirected edge contributes one neighbor entry at each endpoint. Four edges therefore contribute eight entries.

### q_r5b2_graphs_03 — MEDIUM

Source: `lesson_graphs_3.md`

BFS starts at A in a graph with edges AB, AC, BD and CD. Both B and C discover D as a neighbor. If D is marked visited when first enqueued by B, how many times is D enqueued?

- A. Once **(correct)**
- B. Twice
- C. Three times
- D. Never

Explanation: When C is processed, D is already marked visited, even if D has not yet been removed from the queue. Enqueue-time marking prevents a duplicate.

### q_r5b2_sorting_01 — EASY

Source: `sorting_1.md`

Records (score, name) arrive as (4,A), (2,B), (4,C), (2,D). Which output is a stable ascending sort by score?

- A. (2,D), (2,B), (4,A), (4,C)
- B. (2,B), (2,D), (4,A), (4,C) **(correct)**
- C. (2,B), (2,D), (4,C), (4,A)
- D. (4,A), (4,C), (2,B), (2,D)

Explanation: Ascending sorting puts score 2 before score 4. Stability keeps B before D and A before C within equal-score groups.

### q_r5b2_sorting_02 — MEDIUM

Source: `sorting_4.md`

Insertion Sort has a sorted prefix [2, 5, 8] and the next key is 4. What is the array after inserting 4 into that prefix?

- A. [4, 2, 5, 8]
- B. [2, 5, 4, 8]
- C. [2, 4, 5, 8] **(correct)**
- D. [2, 5, 8, 4]

Explanation: 8 and 5 shift right to make space. The shift stops at 2, so 4 is placed immediately after 2.

### q_r5b2_sorting_03 — HARD

Source: `sorting_4.md`

Ascending Insertion Sort processes [4, 3, 2, 1]. How many right shifts of existing elements occur in total?

- A. 3
- B. 4
- C. 12
- D. 6 **(correct)**

Explanation: Inserting 3 shifts one item, inserting 2 shifts two, and inserting 1 shifts three. The total is 1 + 2 + 3 = 6.

### q_r5b2_sorting_04 — HARD

Source: `sorting_4.md`

An Insertion Sort implementation shifts while arr[j].key >= key.key rather than strictly greater. For input [4A, 4B] (equal keys, distinct records), what happens?

- A. It can produce [4B, 4A], breaking stability **(correct)**
- B. It must keep [4A, 4B] because the keys match
- C. It deletes one of the equal-key records
- D. It changes the key values to make them distinct

Explanation: The >= condition shifts 4A when inserting 4B, placing 4B before the earlier record. Strict > avoids moving equal keys ahead of one another.

### q_r5b2_sorting_05 — HARD

Source: `sorting_4.md`

Insertion Sort is inserting 3 into the sorted prefix [2, 6] of array [2, 6, 3]. Why must it save the key 3 before shifting 6 right?

- A. The shift changes the value 3 into an invalid index
- B. The shift overwrites the original array slot containing 3 **(correct)**
- C. The key is needed to allocate a second sorted array
- D. Saving the key prevents all right shifts

Explanation: The assignment arr[2] = arr[1] overwrites the original key slot with 6. Holding 3 separately allows it to be written into the gap at index 1.

### q_r5b2_brute_force_01 — MEDIUM

Source: `lesson_brute_force_1.md`

An exhaustive search checks each integer from 2 through 7 for a square equal to 49. It stops at the first match. How many candidate tests are needed?

- A. 5
- B. 7
- C. 6 **(correct)**
- D. 1

Explanation: The range includes 2, 3, 4, 5, 6 and 7. Only the last candidate matches, so six checks are necessary.

### q_r5b2_brute_force_02 — MEDIUM

Source: `lesson_brute_force_1.md`

A program must find the lowest-cost valid configuration among five candidates. The first valid configuration has cost 12. There is no bound on remaining costs. What should the program do next?

- A. Return 12 immediately
- B. Skip every candidate after the first valid one
- C. Only check the candidate immediately after it
- D. Continue checking the remaining candidates **(correct)**

Explanation: Finding one feasible candidate does not prove that it is optimal. Without a justified bound, the remaining candidates may contain a lower cost.

### q_r5b2_brute_force_03 — MEDIUM

Source: `lesson_brute_force_1.md`

A test harness can choose one of 3 colors and one of 4 sizes independently. To exhaustively test every allowed configuration once, how many tests are needed?

- A. 12 **(correct)**
- B. 7
- C. 4
- D. 3

Explanation: Each of the three colors can be paired with each of the four sizes, giving 3 × 4 = 12 configurations.

### q_r5b2_iteration_recursion_01 — MEDIUM

Source: `lesson_iteration_recursion_1.md`

What value is printed?

```pseudocode
x = 1
for i from 1 through 4 do
    x = x * 2
end for
print(x)
```

- A. 8
- B. 16 **(correct)**
- C. 4
- D. 32

Explanation: The four loop iterations double x from 1 to 2, 4, 8, and finally 16.

### q_r5b2_iteration_recursion_02 — MEDIUM

Source: `lesson_iteration_recursion_3.md`

A recursive function calls f(n - 1) whenever n > 0 and returns immediately at n = 0. Starting with f(3), how many calls are active just as f(0) is entered, including f(0)?

- A. 3
- B. 2
- C. 4 **(correct)**
- D. 1

Explanation: The active chain is f(3), f(2), f(1), f(0). Each caller waits for the next call to return.

### q_r5b2_iteration_recursion_03 — MEDIUM

Source: `lesson_iteration_recursion_3.md`

What is returned by productDown(4)?

```pseudocode
function productDown(n)
    if n == 0 then return 1
    return n * productDown(n - 1)
end function
```

- A. 10
- B. 0
- C. 12
- D. 24 **(correct)**

Explanation: The base case returns the multiplicative identity 1. The pending products are 1 × 1, 2 × 1, 3 × 2 and 4 × 6, giving 24.

### q_r5b2_divide_conquer_01 — EASY

Source: `lesson_divide_conquer_1.md`

A divide-and-conquer maximum finder obtains 11 from the left half and 8 from the right half. What should the combine step return?

- A. 11 **(correct)**
- B. 8
- C. 19
- D. The average, 9.5

Explanation: The maximum of the whole range is the larger of the maxima of its two halves.

### q_r5b2_divide_conquer_02 — EASY

Source: `lesson_divide_conquer_1.md`

A divide-and-conquer maximum finder reaches a subarray containing exactly one value, 7. What should it return?

- A. 0
- B. 7 **(correct)**
- C. An empty array
- D. Split the range again indefinitely

Explanation: A single element is a base case. Its maximum is that element, so no additional splitting is needed.

### q_r5b2_divide_conquer_03 — MEDIUM

Source: `lesson_divide_conquer_3.md`

Two sorted halves are [2, 8] and [3, 5]. What are the first three values emitted by the merge step?

- A. 2, 8, 3
- B. 3, 5, 2
- C. 2, 3, 5 **(correct)**
- D. 2, 3, 8

Explanation: Compare the front elements of the two remaining halves each time. Take 2, then 3, then 5 before copying the remaining 8.

### q_r5b2_divide_conquer_04 — MEDIUM

Source: `lesson_divide_conquer_3.md`

A stable merge compares the front records 6L from the left half and 6R from the right half, with equal key 6. Which is emitted first?

- A. 6R
- B. Both are discarded
- C. Whichever record is stored at the higher address
- D. 6L **(correct)**

Explanation: Taking the left record on a tie preserves the relative order of equal-key records from the original sequence.

### q_r5b2_greedy_01 — MEDIUM

Source: `lesson_greedy_1.md`

Four independent equal-reward tasks are presented in order of costs [6, 2, 3, 4], with budget 9. A program accepts each affordable task in that order. Why should it sort the costs before applying cheapest-first?

- A. The unsorted scan selects 6 and 2, but the sorted scan selects 2, 3 and 4 **(correct)**
- B. Both scans necessarily select the same number of tasks
- C. Sorting changes each task’s cost
- D. The unsorted scan selects all four tasks

Explanation: The unsorted scan consumes eight units on two tasks. Sorting enables the three cheapest tasks to fit exactly within nine units.

### q_r5b2_greedy_02 — MEDIUM

Source: `lesson_greedy_1.md`

A largest-coin-first rule uses denominations 1, 4 and 5 to make amount 8. Which comparison demonstrates that this rule is not always optimal for minimum coin count?

- A. Greedy uses 4+4, but 5+1+1+1 uses fewer coins
- B. Greedy uses 5+1+1+1, but 4+4 uses fewer coins **(correct)**
- C. Both methods must use four coins
- D. Greedy cannot form amount 8

Explanation: The largest coin is 5, leaving 3 ones, for four coins. Two coins of value 4 form 8, so the local rule is not optimal.

### q_r5b2_greedy_03 — HARD

Source: `lesson_greedy_1.md`

The objective changes from maximizing the number of independent tasks to maximizing total reward. Task A costs 2 and rewards 1; task B costs 3 and rewards 10. Budget is 3. What does this show about choosing cheapest first?

- A. The rule still maximizes reward because A is cheaper
- B. Both tasks can be selected together
- C. The rule can be wrong for the new objective: it selects A instead of B **(correct)**
- D. The objective has no effect on a greedy rule’s correctness

Explanation: With budget 3, A leaves only one unit, while choosing B alone earns 10. The rule justified for equal-reward task count is not automatically correct for different rewards.

### q_r5b2_greedy_04 — MEDIUM

Source: `lesson_greedy_1.md`

Independent tasks cost 2, 3, 7 and 9 units. After choosing 2 and 3 under a budget of 8, why can cheapest-first stop?

- A. All tasks have now been selected
- B. The remaining budget is zero
- C. The next task costs less than the remaining budget
- D. The cheapest remaining task costs 7, more than the remaining budget 3 **(correct)**

Explanation: The remaining budget is 8 - 2 - 3 = 3. Every unselected task costs at least 7, so no further task fits.

### q_r5b2_backtracking_01 — EASY

Source: `lesson_backtracking_1.md`

A binary-string generator is building strings of length 3. Its current partial string is 01. Which two immediate choices extend this branch?

- A. 010 and 011 **(correct)**
- B. 001 and 101
- C. 01 and 11
- D. 0100 and 0101

Explanation: Each decision appends a single 0 or 1 to the current prefix. Both children now have the required length of three.

### q_r5b2_backtracking_02 — HARD

Source: `lesson_backtracking_1.md`

A constraint forbids two adjacent 1s in a binary string of length 3. A backtracking search currently has prefix 1. Which complete strings can this branch produce without violating the constraint?

- A. 100 and 110
- B. 100 and 101 **(correct)**
- C. 101 and 111
- D. Only 100

Explanation: The next bit cannot be 1, so the prefix must become 10. Either final bit is allowed, giving exactly 100 and 101; all 11-prefix extensions are invalid.

### q_r5b2_backtracking_03 — MEDIUM

Source: `lesson_backtracking_1.md`

A search uses a mutable list of choices. It appends X and explores all extensions of that choice. Before exploring sibling choice Y, what should it do?

- A. Append Y without removing X
- B. Clear all choices including the parent’s prefix
- C. Remove X, then append Y **(correct)**
- D. Mark every sibling as a valid solution

Explanation: Undo restores the parent state. Keeping X or removing the parent prefix would explore the wrong branch.

### q_r5b2_backtracking_04 — MEDIUM

Source: `lesson_backtracking_1.md`

A generator enumerates every binary string of length 3, choosing 0 before 1, with no pruning. How many complete strings does it produce?

- A. 6
- B. 4
- C. 3
- D. 8 **(correct)**

Explanation: There are two choices at each of three positions: 2 × 2 × 2 = 8 distinct complete strings.

### q_r5b2_dynamic_programming_01 — EASY

Source: `lesson_dynamic_programming_1.md`

A memoized Fibonacci routine has already computed and stored F(6). A later recursive call requests F(6) again. What should happen?

- A. Return the cached result without expanding its children **(correct)**
- B. Compute F(5) and F(4) again first
- C. Delete the cache entry before returning it
- D. Return F(5) because it is a smaller state

Explanation: Memoization reuses the result for the identical state, preventing redundant recursive expansion.

### q_r5b2_dynamic_programming_02 — MEDIUM

Source: `lesson_dynamic_programming_1.md`

Two calls ask for the best remaining route from the same junction, but one call has 2 units of fuel and the other has 5. Fuel affects possible routes. What should a valid memoization key distinguish?

- A. Only the junction
- B. Both the junction and the remaining fuel **(correct)**
- C. Only the order of previous calls
- D. Only the total number of junctions

Explanation: A cached answer must correspond to the same subproblem. Different remaining fuel may allow different routes, so it is part of the state.

### q_r5b2_dynamic_programming_03 — EASY

Source: `lesson_dynamic_programming_2.md`

For bottom-up stair counting with one- or two-step moves, ways(0)=1 and ways(1)=1. Which sequence gives ways(2), ways(3), ways(4), ways(5)?

- A. 1, 2, 3, 5
- B. 2, 4, 8, 16
- C. 2, 3, 5, 8 **(correct)**
- D. 2, 3, 4, 5

Explanation: Each value is the sum of the preceding two: 2, 3, 5, then 8.

### q_r5b2_dynamic_programming_04 — MEDIUM

Source: `lesson_dynamic_programming_2.md`

A tabulation computes dp[i] = dp[i-1] + dp[i-2] for i >= 2. Why would computing dp[5] before dp[3] and dp[4] be incorrect if those entries are not yet initialized?

- A. Tabulation requires every state to be evaluated recursively
- B. The final answer is independent of earlier states
- C. The table must be filled in decreasing order for every recurrence
- D. The recurrence needs the already computed dependency values **(correct)**

Explanation: Bottom-up evaluation must respect dependencies. Here dp[5] needs valid results for dp[4] and dp[3] before it can be calculated.

### q_r5b2_branch_bound_01 — MEDIUM

Source: `lesson_branch_bound_1.md`

A minimization search has a feasible incumbent cost of 20. A partial branch has valid lower bound 17. Does the bound alone justify pruning it?

- A. No, it may still contain a solution cheaper than 20 **(correct)**
- B. Yes, every branch with a smaller bound is worse
- C. Yes, 17 is already the final cost
- D. No, pruning is never possible in Branch and Bound

Explanation: A lower bound of 17 permits a completion with cost below 20; it does not prove such a completion exists. The branch cannot be pruned on this evidence alone.

### q_r5b2_branch_bound_02 — MEDIUM

Source: `lesson_branch_bound_1.md`

A maximization search has feasible incumbent value 40. Two branches have valid upper bounds 38 and 45. Which branch can be pruned when seeking only one optimum or its value?

- A. The branch with upper bound 45
- B. The branch with upper bound 38 **(correct)**
- C. Both branches
- D. Neither branch

Explanation: A branch capped at 38 cannot improve the feasible value 40. A branch capped at 45 could still contain a better solution.

### q_r5b2_branch_bound_03 — MEDIUM

Source: `lesson_branch_bound_1.md`

A minimization search starts with a known feasible cost 30 and discovers a feasible leaf of cost 24. Another branch has lower bound 26. What happens after updating the incumbent?

- A. The incumbent stays 30 and the branch must be explored
- B. The incumbent becomes 26 because it is a bound
- C. The incumbent becomes 24 and the branch with bound 26 can be pruned **(correct)**
- D. The incumbent becomes 24 but every remaining branch must be explored

Explanation: The new feasible leaf improves the incumbent to 24. A valid lower bound of 26 rules out a strictly better solution in that branch.

### q_r5b2_branch_bound_04 — HARD

Source: `lesson_branch_bound_1.md`

A minimization algorithm uses estimated lower bounds to prune. One estimate is greater than the true minimum achievable in its subtree. What is the risk?

- A. Only the memory usage can increase; correctness is unaffected
- B. The estimate guarantees the subtree is infeasible
- C. The incumbent is automatically improved by the estimate
- D. The algorithm may discard a subtree containing a better solution **(correct)**

Explanation: A minimization lower bound must not overestimate the best attainable cost. An invalid overestimate may trigger pruning of a branch that actually improves the incumbent.

## R5-B2 acceptance and closure — 28 December 2026

REQ-004 is fulfilled by the addition of 60 general questions permanently accessible through free lessons. The original 446 question records and 164 previous general entitlement entries are unchanged. The resulting catalog contains 506 questions (224 general, 282 linked), including 152 permanently free general questions across 19 topics (exactly eight each), 111 permanently free lesson-linked questions, and 243 restricted questions. Unrestricted topic pools can exceed eight; eight is a minimum Free coverage requirement, not an upper limit. DEVELOPMENT intentionally bypasses access enforcement, and Premium or an active applicable Lesson Pass can also expose additional eligible questions. Owner acceptance A–C all PASS; owner reports all works correctly with an observation that some topic counts exceed eight. This observation is consistent with unrestricted or expanded access, and is not by itself evidence of an access defect; the owner's actual active access/profile was not independently inspected. No entitlement or profile change is authorized. FIX01 removed only an extra trailing blank line from the review document; 773 normalized hashes verified, 763 protected paths, 10 intervention paths, diff checks PASS. Fresh Android host 1985/1985, Android app 275/275, total 2260/2260, no failures/errors/skips; debug install PASS. Both targeted instrumented tests passed using the actual packaged catalog with simulated Free and Premium access, not real purchases: permanentFreeShowsEightForAllTopicsAndStartsHeapQuiz and premiumIncludesOldRestrictedAndNewFreeQuestionsInHeapQuiz. No iOS build or live commercial validation claimed; no test rerun needed for closure. R5-B3 (REQ-005 feedback and relevant lifecycle review) remains separate and must preserve accepted B1/B2 behavior.
