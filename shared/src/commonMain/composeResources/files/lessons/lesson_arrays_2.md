# Static vs. Dynamic Arrays & Memory

Arrays can be categorized into static arrays and dynamic arrays based on how memory is allocated and managed during execution.

## Static Arrays

A static array has a fixed capacity that is declared when created. Its size cannot change after allocation because memory is reserved in a single fixed contiguous block.

- **Fixed Capacity**: Cannot grow or shrink at runtime.
- **Fast Lookup**: `O(1)` constant time access by index.
- **Memory Overhead**: No per-element link pointers are required by the array itself; the representation may still have metadata or store references.

## Dynamic Arrays

A dynamic array can automatically grow or shrink its size as elements are added or removed.

When an insertion requires capacity beyond the current allocation, a dynamic array typically:
1. Allocates a new, larger memory block (typically doubling its capacity).
2. Copies all existing elements to the new memory block.
3. Frees the old memory block.

Although copying elements takes `O(N)` linear time when resizing occurs, adding an element at the end takes `O(1)` **amortized** constant time over a series of insertions.

## Language Terminology Differences

Different programming languages provide static and dynamic array implementations under different names:

- **C++**: Fixed-size array (`int arr[5]`; storage duration is a separate C++ concept) vs. dynamic array (`std::vector<int>`).
- **Java**: Fixed-length array (`int[] arr = new int[5]`) vs. dynamic array (`ArrayList<Integer>`).
- **Python**: Python's built-in `list` is commonly implemented as a dynamic array, including in CPython.

### Code Example

```pseudocode
// Static array (Fixed size 4)
staticNumbers = [10, 20, 30, 40]

// Dynamic array (Can append elements)
dynamicNumbers = []
dynamicNumbers.append(10)
dynamicNumbers.append(20)
```
```cpp
#include <iostream>
#include <vector>

int main() {
    // Fixed-size static array
    int staticArr[4] = {10, 20, 30, 40};

    // Resizable dynamic array
    std::vector<int> dynamicArr;
    dynamicArr.push_back(10);
    dynamicArr.push_back(20);

    return 0;
}
```
```java
import java.util.ArrayList;

public class StaticVsDynamic {
    public static void main(String[] args) {
        // Fixed-size static array
        int[] staticArr = {10, 20, 30, 40};

        // Resizable dynamic array
        ArrayList<Integer> dynamicArr = new ArrayList<>();
        dynamicArr.add(10);
        dynamicArr.add(20);
    }
}
```
```python
# Python's built-in list is dynamically resizable and does not enforce fixed capacity.
python_list = [10, 20, 30, 40]

# Dynamic array (Python list resizes automatically)
dynamic_arr = []
dynamic_arr.append(10)
dynamic_arr.append(20)
```

**Input and result:** the four-element array remains `[10, 20, 30, 40]`. Starting with an empty dynamic array and appending 10 then 20 produces `[10, 20]`, with logical size 2. Internal capacity depends on the implementation.

**Practical application:** A fixed set of twelve monthly totals can use a fixed-size array; an expanding list of transactions needs a resizable collection.

## Summary

Static arrays offer low-overhead fixed memory allocation, while dynamic arrays provide automatic resizing with amortized `O(1)` append operations.
