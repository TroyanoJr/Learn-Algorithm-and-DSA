# Building a Heap

There are two common ways to turn `n` values into a **min-heap**:

- Insert values one at a time and sift each new value up. This takes `O(n log n)` in the worst case.
- Use **bottom-up build-heap**: treat the array as a complete tree and sift down each internal node, starting with the last non-leaf and moving toward the root. This takes `O(n)` overall.

Leaves already satisfy the heap property because they have no children. In a zero-based array of length `n`, the last non-leaf index is `floor(n / 2) - 1`.

## Bottom-Up Trace

Build a min-heap from `[9, 4, 7, 1, 0, 3]`. The last non-leaf is index 2.

- **Initial** — State: `[9, 4, 7, 1, 0, 3]`; Start from the last non-leaf, index 2.
- **Sift down index 2** — State: `[9, 4, 3, 1, 0, 7]`; Swap 7 with its smaller child 3 at index 5.
- **Sift down index 1** — State: `[9, 0, 3, 1, 4, 7]`; Choose smaller child 0 at index 4 and swap with 4; index 4 is a leaf.
- **Sift down index 0** — State: `[0, 9, 3, 1, 4, 7]`; Choose smaller child 0 at index 1 and swap with 9.
- **Continue at index 1** — State: `[0, 1, 3, 9, 4, 7]`; Choose smaller child 1 at index 3 and swap with 9. Index 3 is a leaf; the min-heap is complete.

The result `[0, 1, 3, 9, 4, 7]` is a min-heap.

### Pseudocode

```pseudocode
// Build from the last non-leaf toward the root, restoring each subtree.
procedure buildMinHeap(array)
    for i = floor(length(array) / 2) - 1 down to 0
        siftDownMin(array, i)
    end for
end procedure

// Input: [9, 4, 7, 1, 0, 3].
// Result after building the min-heap: [0, 1, 3, 9, 4, 7].
```

```cpp
// Build from the last non-leaf toward the root, restoring each subtree.
void siftDownMin(std::vector<int>& a, int i, int n) {
    while (2 * i + 1 < n) {
        int child = 2 * i + 1;
        if (child + 1 < n && a[child + 1] < a[child]) ++child;
        if (a[i] <= a[child]) break;
        std::swap(a[i], a[child]);
        i = child;
    }
}
void buildMinHeap(std::vector<int>& a) {
    for (int i = static_cast<int>(a.size()) / 2 - 1; i >= 0; --i)
        siftDownMin(a, i, static_cast<int>(a.size()));
}

// Input: [9, 4, 7, 1, 0, 3].
// Result after building the min-heap: [0, 1, 3, 9, 4, 7].
```
```java
// Build from the last non-leaf toward the root, restoring each subtree.
static void siftDownMin(int[] a, int i, int n) {
    while (2 * i + 1 < n) {
        int child = 2 * i + 1;
        if (child + 1 < n && a[child + 1] < a[child]) child++;
        if (a[i] <= a[child]) break;
        int temp = a[i]; a[i] = a[child]; a[child] = temp;
        i = child;
    }
}
static void buildMinHeap(int[] a) {
    for (int i = a.length / 2 - 1; i >= 0; i--) siftDownMin(a, i, a.length);
}

// Input: [9, 4, 7, 1, 0, 3].
// Result after building the min-heap: [0, 1, 3, 9, 4, 7].
```
```python
# Build from the last non-leaf toward the root, restoring each subtree.
def sift_down_min(a, i, n):
    while 2 * i + 1 < n:
        child = 2 * i + 1
        if child + 1 < n and a[child + 1] < a[child]:
            child += 1
        if a[i] <= a[child]:
            break
        a[i], a[child] = a[child], a[i]
        i = child

def build_min_heap(a):
    for i in range(len(a) // 2 - 1, -1, -1):
        sift_down_min(a, i, len(a))

# Input: [9, 4, 7, 1, 0, 3].
# Result after building the min-heap: [0, 1, 3, 9, 4, 7].
```

The C++ example needs `<vector>` and `<utility>`. All three implementations mutate the input array in place and use the same child-selection rule as the trace.

### Why the Cost Is O(n)

Although one sift-down can take `O(log n)`, most nodes are near the leaves and can move only a short distance. At most about `n/2` nodes have height at least one, at most about `n/4` have height at least two, and so on. Summing these height bounds gives a geometric series of `O(n)` total work, so bottom-up construction is `O(n)`, not `O(n log n)`. Empty and single-item arrays need no sift-down; the iterative implementations use `O(1)` auxiliary space. Building by repeated insertion does not have this advantage.

**Input and result:** call bottom-up construction with `[9, 4, 7, 1, 0, 3]`. The same array becomes `[0, 1, 3, 9, 4, 7]`.

**Practical application:** When a scheduler receives an initial batch of tasks, bottom-up heap construction initializes the priority queue in linear time.

## Summary

Start at the last parent and sift down toward index 0. This uses the complete-tree shape to build a heap in linear time.
