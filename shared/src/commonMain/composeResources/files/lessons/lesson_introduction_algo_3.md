# Time and Space Complexity

An algorithm's **time complexity** describes how its operation count grows with input size, not the elapsed seconds measured on a particular device. Hardware, input values, language and implementation influence actual runtime. **Auxiliary space** is the extra storage an algorithm uses beyond the input; input storage is counted separately.

## Growth Bounds

Big-O gives an asymptotic upper bound, Big-Omega (Ω) a lower bound, and Big-Theta (Θ) a tight bound. These describe growth for sufficiently large inputs, ignoring constant factors. They are bounds rather than synonyms for worst, best and average cases. A linear scan can take Θ(1) comparisons in its best case, Θ(n) in its worst case, and Θ(n) on average under a uniform assumption about a present target's position. State the distribution when discussing an average.

## Amortized Work

**Amortized** analysis bounds the average work per operation over a sequence, even if an individual operation is expensive. For example, doubling a full dynamic array occasionally copies its items, but a sequence of n appends starting empty takes O(n) total work, or O(1) amortized per append. An individual resize can still take O(n).

## Compare Growth Rates

| Growth | Representative function | Example |
| --- | --- | --- |
| Constant | 1 | Array access by index |
| Logarithmic | log₂ n | Halving a search interval |
| Linear | n | One full scan |
| Linearithmic | n log₂ n | Merge sort |
| Quadratic | n² | Two nested full scans |
| Exponential | 2ⁿ | Enumerating all subsets |

The visualizer compares these representative functions for positive n, not measured execution times. A logarithmic display scale may be useful when the values differ greatly; read the actual values alongside it. At n = 4 the functions above yield 1, 2, 4, 8, 16 and 16. Different algorithms may have constants that change their practical ranking for small inputs.

## Code Example: Counting Elements

This example counts the elements in a collection. It performs n loop iterations, runs in Θ(n) time and uses Θ(1) auxiliary space, excluding the input.

```pseudocode
function count(a)
    total = 0
    for each value in a: total = total + 1
    return total
// Input: [3, 5, 7].
// Result: 3 elements.
```
```cpp
#include <iostream>
#include <vector>
int count(const std::vector<int>& a) {
    int total = 0;
    for (int value : a) { (void)value; ++total; }
    return total;
}
int main() { std::cout << count({3, 5, 7}); }
// Input: [3, 5, 7].
// Result: 3 elements.
```
```java
class CountExample {
    static int count(int[] a) {
        int total = 0;
        for (int value : a) total++;
        return total;
    }
    public static void main(String[] args) {
        System.out.println(count(new int[]{3, 5, 7}));
    }
}
// Input: [3, 5, 7].
// Result: 3 elements.
```
```python
def count(a):
    total = 0
    for value in a:
        total += 1
    return total

print(count([3, 5, 7]))
# Input: [3, 5, 7].
# Result: 3 elements.
```

Each program prints `3`.

**Practical application:** Before processing a million log records, compare a single scan with an algorithm that compares every pair. The scan grows linearly, while pairwise work grows quadratically. Benchmark actual code when elapsed time matters.
