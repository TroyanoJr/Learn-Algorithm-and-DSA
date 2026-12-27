# Binary Search Boundaries

When a sorted array contains duplicates, finding any matching element is not enough to identify the whole matching range. A **lower bound** is the first position whose value is at least the target. An **upper bound** is the first position whose value is greater than the target. Either position may equal the array length, meaning insertion at the end.

Both searches maintain a half-open interval `[low, high)`: `low` is included and `high` is excluded. Compare the midpoint and discard the half that cannot contain the boundary. An empty array starts with `[0, 0)` and returns 0 without reading an element. Input must be sorted in nondecreasing order.

## Guided Example

For `[1, 2, 4, 4, 4, 7, 9]` and target `4`, lower bound is 2 and upper bound is 5. The first occurrence is 2, and the last is 4 (upper bound minus one). Check that the lower bound is in range and equal to the target before reporting either occurrence. If the target is missing, both bounds give its insertion position and there is no first or last occurrence. For example, target `6` has insertion position 5.

## Code Example: Boundary Search

```pseudocode
function bound(a, target, upper)
    low = 0; high = length(a)
    while low < high
        mid = low + (high - low) / 2
        if a[mid] < target or (upper and a[mid] == target)
            low = mid + 1
        else
            high = mid
    return low
// Input: [1, 2, 4, 4, 4, 7, 9], target 4.
// Result: lower=2, upper=5; first=2, last=4.
```

```cpp
#include <iostream>
#include <vector>
int bound(const std::vector<int>& a, int target, bool upper) {
    int low = 0, high = static_cast<int>(a.size());
    while (low < high) {
        int mid = low + (high - low) / 2;
        if (a[mid] < target || (upper && a[mid] == target)) low = mid + 1;
        else high = mid;
    }
    return low;
}
int main() {
    std::vector<int> a{1, 2, 4, 4, 4, 7, 9};
    int lo = bound(a, 4, false), hi = bound(a, 4, true);
    if (lo < static_cast<int>(a.size()) && a[lo] == 4)
        std::cout << "first=" << lo << " last=" << hi - 1;
}
// Input: [1, 2, 4, 4, 4, 7, 9], target 4.
// Result: lower=2, upper=5; first=2, last=4.
```

```java
class BoundaryExample {
    static int bound(int[] a, int target, boolean upper) {
        int low = 0, high = a.length;
        while (low < high) {
            int mid = low + (high - low) / 2;
            if (a[mid] < target || (upper && a[mid] == target)) low = mid + 1;
            else high = mid;
        }
        return low;
    }
    public static void main(String[] args) {
        int[] a = {1, 2, 4, 4, 4, 7, 9};
        int lo = bound(a, 4, false), hi = bound(a, 4, true);
        if (lo < a.length && a[lo] == 4)
            System.out.println("first=" + lo + " last=" + (hi - 1));
    }
}
// Input: [1, 2, 4, 4, 4, 7, 9], target 4.
// Result: lower=2, upper=5; first=2, last=4.
```

```python
def bound(a, target, upper):
    low, high = 0, len(a)
    while low < high:
        mid = low + (high - low) // 2
        if a[mid] < target or (upper and a[mid] == target):
            low = mid + 1
        else:
            high = mid
    return low

a = [1, 2, 4, 4, 4, 7, 9]
lo, hi = bound(a, 4, False), bound(a, 4, True)
if lo < len(a) and a[lo] == 4:
    print(f"first={lo} last={hi - 1}")
# Input: [1, 2, 4, 4, 4, 7, 9], target 4.
# Result: lower=2, upper=5; first=2, last=4.
```

Each example prints `first=2 last=4`. Given sorted input, each bound search takes O(log n) time for nonempty input and O(1) auxiliary space in the code above. The teaching trace additionally checks sortedness in O(n) time and stores the O(log n) steps. Together the bounds also count occurrences as `upper - lower`.

**Practical application:** In a sorted event log, use the lower and upper bounds of a timestamp to find every record with that timestamp without scanning the entire log.
