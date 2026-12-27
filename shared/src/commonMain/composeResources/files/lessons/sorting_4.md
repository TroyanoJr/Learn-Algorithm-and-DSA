# Insertion Sort

Insertion sort builds the final sorted array one item at a time by taking each element from the unsorted portion and inserting it into its correct position within the sorted portion.

Imagine sorting cards in your hand: you take one card at a time and slide it into its proper spot among the cards you already hold.

## Key Concepts

- **Sorted Subarray**: Maintains a growing sorted region on the left (`0` to `i - 1`).
- **Shifting Elements**: Rather than swapping repeatedly like Bubble Sort, Insertion Sort shifts larger elements one position to the right to create an open slot for `key`.
- **Adaptive Performance**: The work is `O(N + I)` for `I` inversions, because shifts correspond to inverted pairs. Already sorted input has `I = 0` and takes `O(N)`; nearly sorted inputs with few inversions need few shifts.
- **Stability**: Insertion Sort is **stable** because items are only shifted when strictly greater than `key` (`arr[j] > key`).
- **Complexity**:
  - **Best Case**: `O(N)` on pre-sorted data (1 comparison per item, 0 shifts).
  - **Average Case**: `O(N²)` for randomly ordered distinct elements.
  - **Worst Case**: `O(N²)` on reverse-ordered data.
  - **Auxiliary Space**: `O(1)` in-place.

### Code Example: Insertion Sort Implementation

```pseudocode
function insertionSort(arr):
    n = length(arr)
    for i from 1 to n - 1 do
        key = arr[i]
        j = i - 1
        // Shift elements of sorted region that are greater than key right
        while j >= 0 and arr[j] > key do
            arr[j + 1] = arr[j]
            j = j - 1
        end while
        // Insert key into created open slot
        arr[j + 1] = key
    end for

// Input: [2, 5, 4].
// Result: [2, 4, 5] in the same array.
```
```cpp
#include <vector>

void insertionSort(std::vector<int>& arr) {
    int n = arr.size();
    for (int i = 1; i < n; i++) {
        int key = arr[i];
        int j = i - 1;
        // Shift elements of sorted region that are greater than key right
        while (j >= 0 && arr[j] > key) {
            arr[j + 1] = arr[j];
            j--;
        }
        // Insert key into created open slot
        arr[j + 1] = key;
    }
}

// Input: [2, 5, 4].
// Result: [2, 4, 5] in the same array.
```
```java
public class InsertionSort {
    public static void insertionSort(int[] arr) {
        int n = arr.length;
        for (int i = 1; i < n; i++) {
            int key = arr[i];
            int j = i - 1;
            // Shift elements of sorted region that are greater than key right
            while (j >= 0 && arr[j] > key) {
                arr[j + 1] = arr[j];
                j--;
            }
            // Insert key into created open slot
            arr[j + 1] = key;
        }
    }
}

// Input: [2, 5, 4].
// Result: [2, 4, 5] in the same array.
```
```python
def insertion_sort(arr):
    n = len(arr)
    for i in range(1, n):
        key = arr[i]
        j = i - 1
        # Shift elements of sorted region that are greater than key right
        while j >= 0 and arr[j] > key:
            arr[j + 1] = arr[j]
            j -= 1
        # Insert key into created open slot
        arr[j + 1] = key

# Input: [2, 5, 4].
# Result: [2, 4, 5] in the same array.
```

**Call example:** sort `[2, 5, 4]`. After the key 4 is inserted, the same array contains `[2, 4, 5]`. No new sorted array is returned.

**Practical application:** Insertion Sort is useful for short, nearly sorted runs, such as a small batch of timestamped records that arrives almost in order.

## Summary

Insertion Sort is adaptive and stable: it takes `O(N)` time on sorted input and `O(N + I)` for `I` inversions, making it useful for small inputs or those with few inversions.
