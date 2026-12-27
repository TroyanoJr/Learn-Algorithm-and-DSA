# Priority Queues and Heap Sort

A **priority queue** removes the item with highest priority, not necessarily the item that arrived first. A binary heap is a common implementation. A min-heap treats the smallest key as highest priority; a max-heap treats the largest key as highest priority.

Typical binary-heap costs are:

- Insert an item: `O(log n)` heap work, or amortized `O(log n)` with a geometrically growing backing array; a resize can make one insertion `O(n)`.
- Peek at the highest-priority item: `O(1)` for a non-empty heap.
- Extract that item: `O(log n)` heap work, assuming end removal does not copy storage. Empty-queue behavior and equal-priority tie order depend on the implementation.

The visualizer in this lesson demonstrates Heap Sort. To see the heap operations that support a priority queue, revisit Heap Insertion and Sift Up, and Extracting the Root and Sift Down in the preceding lessons.

## Heap Sort with a Max-Heap

Heap Sort sorts an array in place by first making a **max-heap**, then repeatedly swapping the root (the largest remaining value) with the last item in the unsorted prefix. Shrink the heap boundary and sift the new root down. The sorted suffix grows from right to left.

For `[4, 1, 3, 2]`, bottom-up construction produces max-heap `[4, 2, 3, 1]`:

- **Initial max-heap** — State: `[4, 2, 3, 1]`; All four elements are in the active heap.
- **Move 4 to sorted suffix** — State: `[1, 2, 3, 4]`; Swap indices 0 and 3. Active heap indices 0–2; sorted suffix [4].
- **Sift down** — State: `[3, 2, 1, 4]`; Swap 1 with the larger child 3. The active prefix is a max-heap again.
- **Move 3 to sorted suffix** — State: `[1, 2, 3, 4]`; Swap indices 0 and 2. Active heap indices 0–1; sorted suffix [3, 4].
- **Sift down** — State: `[2, 1, 3, 4]`; Swap 1 with its child 2 to restore the heap property.
- **Move 2 to sorted suffix** — State: `[1, 2, 3, 4]`; Swap indices 0 and 1. Only one element remains active; the full array is sorted.

Building the heap takes `O(n)`. There are `n - 1` extractions, each with at most `O(log n)` sift-down, so Heap Sort takes `O(n log n)` time. The standard array implementation sorts in place and uses `O(1)` auxiliary space (ignoring a constant-sized temporary for swaps). It is not generally stable.

## Data Structure vs. Algorithm

A **heap** is the parent-child-ordered tree structure that supports efficient priority operations. **Heap Sort** is a sorting algorithm that uses a heap arrangement to order an entire array. Using a heap as a priority queue does not by itself mean the program is performing Heap Sort.

**Practical application:** A memory-constrained device sorts a list of numeric readings. Heap Sort gives a worst-case O(n log n) time guarantee and uses constant extra space in an iterative in-place implementation. It is not stable, so it is unsuitable when equal-key records must retain their order.

## Summary

Heaps make repeated priority access efficient. Heap Sort uses a max-heap and an in-place shrinking boundary to produce ascending order in `O(n log n)` time and `O(1)` auxiliary space.
