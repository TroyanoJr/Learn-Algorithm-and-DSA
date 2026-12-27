# Extracting the Root and Sift Down

The root of a **min-heap** is the minimum; the root of a **max-heap** is the maximum. Extracting it returns that value, moves the final array item to the root, removes the final slot, and sifts the replacement down until parent-child order is restored.

## Min-Heap Trace

Begin with `[1, 5, 2, 9, 7, 8, 3]`:

- **Initial** — State: `[1, 5, 2, 9, 7, 8, 3]`; Save root 1 as the extracted value.
- **Replace root** — State: `[3, 5, 2, 9, 7, 8]`; Move final value 3 to index 0 and remove its old slot.
- **Swap with smaller child** — State: `[2, 5, 3, 9, 7, 8]`; Compare children 5 and 2; swap 3 with 2 at index 2.
- **Stop** — State: `[2, 5, 3, 9, 7, 8]`; At index 2, the only child is 8. Since 3 <= 8, no swap is needed. Return 1.

The extracted value is `1` and the remaining array is a valid min-heap. For a max-heap, choose the larger child and swap while the parent is smaller.

### Pseudocode

```pseudocode
// Replace the root and repeatedly choose the smaller child to restore min-heap order.
procedure extractMin(heap)
    if heap is empty: error
    result = heap[0]
    heap[0] = heap[last index]
    remove final array entry
    i = 0
    while left child index 2*i + 1 is inside heap
        child = left child index
        right = child + 1
        if right is inside heap and heap[right] < heap[child]
            child = right
        if heap[i] <= heap[child]
            break
        swap(heap[i], heap[child])
        i = child
    end while
    return result
end procedure

// Input: heap [1, 5, 2, 9, 7, 8, 3].
// Returns 1; remaining heap: [2, 5, 3, 9, 7, 8].
```

```cpp
// Replace the root and repeatedly choose the smaller child to restore min-heap order.
int extractMin(std::vector<int>& heap) {
    int result = heap[0];
    heap[0] = heap.back();
    heap.pop_back();
    for (int i = 0; 2 * i + 1 < static_cast<int>(heap.size());) {
        int child = 2 * i + 1;
        if (child + 1 < static_cast<int>(heap.size()) && heap[child + 1] < heap[child]) ++child;
        if (heap[i] <= heap[child]) break;
        std::swap(heap[i], heap[child]);
        i = child;
    }
    return result;
}

// Input: heap [1, 5, 2, 9, 7, 8, 3].
// Returns 1; remaining heap: [2, 5, 3, 9, 7, 8].
```
```java
// Replace the root and repeatedly choose the smaller child to restore min-heap order.
static int extractMin(List<Integer> heap) {
    int result = heap.get(0);
    heap.set(0, heap.get(heap.size() - 1));
    heap.remove(heap.size() - 1);
    for (int i = 0; 2 * i + 1 < heap.size();) {
        int child = 2 * i + 1;
        if (child + 1 < heap.size() && heap.get(child + 1) < heap.get(child)) child++;
        if (heap.get(i) <= heap.get(child)) break;
        Collections.swap(heap, i, child);
        i = child;
    }
    return result;
}

// Input: heap [1, 5, 2, 9, 7, 8, 3].
// Returns 1; remaining heap: [2, 5, 3, 9, 7, 8].
```
```python
# Replace the root and repeatedly choose the smaller child to restore min-heap order.
def extract_min(heap):
    result = heap[0]
    heap[0] = heap[-1]
    heap.pop()
    i = 0
    while 2 * i + 1 < len(heap):
        child = 2 * i + 1
        if child + 1 < len(heap) and heap[child + 1] < heap[child]:
            child += 1
        if heap[i] <= heap[child]:
            break
        heap[i], heap[child] = heap[child], heap[i]
        i = child
    return result

# Input: heap [1, 5, 2, 9, 7, 8, 3].
# Returns 1; remaining heap: [2, 5, 3, 9, 7, 8].
```

These function examples assume a non-empty valid heap; production code should handle the empty case before indexing. For a singleton, the sole value is returned and the resulting heap is empty. Equal values need no swap. The C++ version needs `<vector>` and `<utility>`; Java needs `java.util.*` and a random-access list such as `ArrayList`.

Each step moves down at most one level, so extraction takes `O(log n)` worst-case time and `O(1)` auxiliary space for these iterative implementations, assuming constant-time indexed access and end removal without copying. A shrinking dynamic array can occasionally copy its storage. Peeking at the root without removing it takes `O(1)`. A max-heap uses the same procedure with comparisons reversed.

**Input and result:** call extraction with `[1, 5, 2, 9, 7, 8, 3]`. It returns 1 and mutates the remaining heap to `[2, 5, 3, 9, 7, 8]`.

**Practical application:** An event simulator repeatedly extracts the event with the earliest timestamp and restores the heap for the next event.

## Summary

Move the last value to the root and repeatedly swap with the appropriate (smallest for min-heap, largest for max-heap) child. Choosing the correct child is essential when both children exist.
