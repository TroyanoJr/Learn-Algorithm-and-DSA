# Hash Table Operations and Complexity

Hash tables can provide expected O(1) bucket or probe work for **insertion**, **lookup**, and **deletion** under a suitable hash distribution and controlled load. These bounds assume constant-cost hashing and key comparison; variable-length keys add their own cost. Understanding performance also requires the **load factor** and **resizing and rehashing**.

## Key Concepts

- **Load Factor (alpha)**: The ratio of stored keys k to table capacity N: alpha = k/N.
- **Rehashing**: The process of allocating a larger array and reinserting all existing keys into the new array using the new capacity.
- **Expected Time Complexity**: O(1) for `insert`, `get`, and `remove` under those assumptions; insertion also relies on amortizing occasional resizes.
- **Worst-Case Time Complexity**: O(k) for a single lookup or ordinary insertion when k keys collide; a bounded linear-probing scan can instead examine up to N table slots.

## Operations and Complexity Summary

- **Lookup (`get`)** — Expected case: O(1); worst case: O(k) in a chain or O(N) for a bounded probe scan. With controlled load and suitably distributed keys, expected lookup is O(1); it can traverse O(k) colliding entries or scan up to N slots.
- **Insertion (`insert`)** — Expected amortized case: O(1); the worst case depends on collisions and any rebuild. Expected amortized insertion is O(1) under suitable distribution and geometric resizing. An individual insertion can scan many entries or slots; rehash cost depends on the collision strategy.
- **Deletion (`remove`)** — Expected case: O(1); worst case: O(k) in a chain or O(N) for a bounded probe scan. Deletion finds the key in O(1) average time and unlinks it or marks it as deleted.

With open addressing, a deleted slot cannot simply become a never-used empty slot: a lookup might stop there and miss a key placed later in the same probe sequence. Instead, a **tombstone** marks the slot as deleted. Lookup continues past tombstones and stops at a never-used slot or after checking the full probe sequence. Insertion may reuse a tombstone, but must continue searching far enough to rule out an existing copy of the key before inserting. For example, if A and B collide and B is placed after A, deleting A with a tombstone still allows a lookup to reach B. Rehashing can remove accumulated tombstones.

## Load Factor and Resizing

As elements are added to a hash table, the load factor alpha = k/N increases:
1. A low alpha (e.g. alpha < 0.5) helps only when the hash function distributes the actual keys well; a poor distribution can still cause many collisions.
2. As alpha grows, expected collision and probe costs grow under standard distribution assumptions. Some implementations choose a threshold such as 0.75, but thresholds vary by collision strategy.
3. To restore typical average-case efficiency when the hash function distributes keys well, the table **resizes** (doubles its capacity N -> 2N) and performs **rehashing**. The rehashing steps are:
- **Rehashing step 1:** Allocate a new array of size 2N.
- **Rehashing step 2:** Compute a non-negative index for the new capacity, for example `floorMod(hash(key), 2N)`, for every existing entry and insert it into the new array. An implementation may reuse a cached hash value.
- **Rehashing cost:** With O(k + N) rebuild work and geometric growth, the rebuild cost amortizes over insertions. This assumes efficient reinsertion; severe collisions can make rebuilding more expensive (for example O(k²) with repeated linear probing).

### Code Example: Rehashing / Resizing Check

The following code checks if the load factor exceeds 0.75 after adding an item, triggering a capacity doubling.

```pseudocode
capacity = 4
size = 3
// Adding 4th item
size = size + 1
loadFactor = size / capacity

if loadFactor > 0.75 then
    capacity = capacity * 2
    print("Resized to", capacity)
else
    print("Capacity remains", capacity)
end if
```
```cpp
#include <iostream>

int main() {
    int capacity = 4;
    int size = 3;

    // Adding 4th item
    size++;
    double loadFactor = static_cast<double>(size) / capacity;

    if (loadFactor > 0.75) {
        capacity *= 2;
        std::cout << "Resized to " << capacity << '\n';
    } else {
        std::cout << "Capacity remains " << capacity << '\n';
    }
}
```
```java
// Check the load after insertion; a real resize must rehash existing entries.
class ResizingExample {
    public static void main(String[] args) {
        int capacity = 4;
        int size = 3;

        size++;
        double loadFactor = (double) size / capacity;

        if (loadFactor > 0.75) {
            capacity *= 2;
            System.out.println("Resized to " + capacity);
        } else {
            System.out.println("Capacity remains " + capacity);
        }
    }
}
```
```python
# Check the load after insertion; a real resize must rehash existing entries.
capacity = 4
size = 3

size += 1
load_factor = size / capacity

if load_factor > 0.75:
    capacity *= 2
    print("Resized to", capacity)
else:
    print("Capacity remains", capacity)
```

## Remember

- Hash table operations have **expected O(1) table work** when hashing distributes keys well, load is controlled, and hash and equality costs are constant.
- Higher load can increase collision and probe costs; a particular threshold such as 0.75 is an implementation choice.
- Geometric resizing can preserve expected amortized O(1) insertion when rebuilding and hash distribution satisfy the assumptions above.

**Practical application:** A cache that receives many new product records may need more buckets. Resizing and redistributing existing keys helps keep lookup efficient on average, although the resize itself takes extra work.

**Example input and result:** Capacity 4 with 3 entries becomes 4 entries after insertion. Load factor 1.0 exceeds 0.75, so the example prints `Resized to 8`. This illustrates the resize decision, not a full rehash implementation.

## Summary

Under the stated distribution, load and key-cost assumptions, hash tables offer expected O(1) table operations. Resizing and rehashing can help maintain those conditions; they do not eliminate worst-case collisions.
