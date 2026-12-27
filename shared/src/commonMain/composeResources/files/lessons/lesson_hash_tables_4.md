# Applications, Trade-offs, and Practical Design

Hash tables are among the most versatile data structures in software engineering. Understanding when to use them—and when another structure is superior—is a fundamental skill for algorithm design.

## Key Applications of Hash Tables

- **Dictionaries / Associated Maps**: Storing key-value pairs (e.g., user profiles mapped by user ID).
- **Frequency Counting**: Counting occurrences of elements (e.g. word frequency in a document).
- **Caching (LRU Cache)**: Using a hash map to locate cached entries in expected `O(1)` table work under suitable assumptions; an LRU cache also needs an ordering structure for eviction.
- **Set Operations & Duplicate Detection**: Checking if an item has been seen before in `O(1)` average time.

## Data Structure Comparisons

| Property / Operation | Hash Table | Unsorted Array | Unsorted Linked List | Balanced BST (Tree) |
|---|---|---|---|---|
| **Lookup by Key** | `O(1)` average | `O(N)` | `O(N)` | `O(log N)` |
| **Insertion** | expected `O(1)` amortized | `O(1)` amortized at dynamic-array end / `O(N)` middle | `O(1)` at head | `O(log N)` |
| **Key Ordering** | Unordered | Unordered | Unordered | **Sorted** |
| **Range Queries** | Full bucket scan `O(capacity + N)` | Inefficient (`O(N)`) | Inefficient (`O(N)`) | Efficient (`O(log N + k)`) |

Here `N` is the number of entries and `k` is the number of reported keys. A hash-table range scan depends on its representation; a full bucket scan can inspect capacity as well as entries. Expected hash-table costs assume suitable distribution and constant-cost hashing and equality.

## Key Trade-offs & Common Pitfalls

1. **Unordered Keys**: Hash tables do not maintain keys in sorted order. For range queries (e.g. "find all items between 10 and 20"), a balanced binary search tree is more appropriate. A binary heap efficiently exposes one extreme (min or max, depending on heap type), but does not provide efficient general range queries.
2. **Mutable Keys**: Changing fields used by hashing or equality while a key is stored can make it unfindable or violate the map's contract. Prefer immutable keys, or keep those fields unchanged until the key is removed.
3. **Worst-case Degradation**: If a malicious user supplies keys that all hash to the same bucket (hash collision attack), performance degrades from `O(1)` to `O(N)`. Modern runtimes use randomized seed hashing to mitigate this risk.

### Code Example: Frequency Counting with a Hash Map

The following code counts how many times each character appears in a string using a frequency map.

```pseudocode
// Accumulate a count for each key, starting from zero when absent.
text = "aab"
counts = empty map

for each char in text do
    if keyExists(counts, char) then
        counts[char] = counts[char] + 1
    else
        counts[char] = 1
    end if
end for

print(counts["a"])
```
```cpp
// Accumulate a count for each key, starting from zero when absent.
#include <iostream>
#include <unordered_map>
#include <string>

int main() {
    std::string text = "aab";
    std::unordered_map<char, int> counts;

    for (char c : text) {
        counts[c]++;
    }

    std::cout << counts['a'] << '\n';
}
```
```java
// Accumulate a count for each key, starting from zero when absent.
import java.util.HashMap;
import java.util.Map;

class FrequencyCounter {
    public static void main(String[] args) {
        String text = "aab";
        Map<Character, Integer> counts = new HashMap<>();

        for (char c : text.toCharArray()) {
            counts.put(c, counts.getOrDefault(c, 0) + 1);
        }

        System.out.println(counts.get('a'));
    }
}
```
```python
# Accumulate a count for each key, starting from zero when absent.
text = "aab"
counts = {}

for char in text:
    counts[char] = counts.get(char, 0) + 1

print(counts['a'])
```

## Remember

- Under those assumptions, hash tables support expected `O(1)` work per key lookup or frequency update; counting `n` input items takes expected `O(n)` total work.
- Hash tables do not keep keys sorted; use balanced trees for range queries or ordered iterations.
- Keep each stored key's hash and equality behavior stable; immutable keys are a simple way to do that. Rehashing can still move an entry to a different bucket.

**Example input and result:** For `aab`, the frequencies are a → 2 and b → 1; the example prints `2`.

## Summary

Hash tables enable fast key-based lookups and set operations. Choose hash tables when average `O(1)` lookup is paramount and key ordering is not required.
