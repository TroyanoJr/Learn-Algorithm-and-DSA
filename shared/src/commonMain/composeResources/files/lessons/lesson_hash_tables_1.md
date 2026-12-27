# Hash Table Fundamentals and Hash Functions

A **hash table** (or hash map) is a data structure that stores data as **key-value pairs**. It provides extremely fast search, insertion, and deletion operations by computing a hash value from a key and reducing it to an array index.

## Key Concepts

- **Key-Value Pair**: Data stored as an association where a unique **key** maps to an associated **value** (e.g. student ID `"S102"` maps to name `"Alice"`).
- **Hash Function**: A deterministic function that takes an arbitrary key and computes an integer hash value.
- **Bucket Index**: For a positive capacity, a non-negative index derived from the hash value, for example `index = floorMod(hash(key), capacity)`. Some languages' `%` can return a negative remainder for a negative hash.
- **Buckets**: The array slots that store the entries of the hash table.

## How Hash Tables Work

In a standard array, accessing element `A[i]` is instant `O(1)` because `i` is an integer index. However, if keys are strings (like `"apple"`), floating-point numbers, or complex objects, they cannot be directly used as array indices.

A table can use a hash function and an index-reduction step to locate a bucket:

1. Pass the key into the hash function to get a numerical hash value: `hash("apple") = 97321`.
2. Map the hash value to a valid array index within `0` to `capacity - 1`: `index = 97321 % 10 = 1`.
3. Store or look up the value associated with `"apple"` at array index `1`.

## Properties of a Good Hash Function

- **Deterministic**: While an entry is stored, equal keys must produce equal hash values under the table's hash function. A hash seed can differ between table instances or program runs.
- **Fast Computation**: Hash computation cost depends on the key and hash function; this character-by-character example takes O(m) time for a key of length m. Hash-table lookup and insertion are typically average O(1) when keys are well distributed and the load factor is controlled, but collisions can make them O(N).
- **Uniform Distribution**: Keys should be evenly distributed across all array buckets to minimize collisions.

### Code Example: Basic Hash Calculation

The following versions demonstrate calculating a bucket index from the short ASCII string `CAT` using a simple character-sum hash function and positive capacity. The sum is non-negative in this example; a production implementation must also handle negative hash values and numeric overflow.

```pseudocode
// Sum character codes, then reduce modulo capacity to obtain a bucket index.
function hashKey(key, capacity)
    sum = 0
    for each char in key do
        sum = sum + charCode(char)
    end for
    return sum % capacity
end function

capacity = 10
index = hashKey("CAT", capacity)
print(index)
```
```cpp
// Sum character codes, then reduce modulo capacity to obtain a bucket index.
#include <iostream>
#include <string>

int hashKey(const std::string& key, int capacity) {
    int sum = 0;
    for (char c : key) {
        sum += static_cast<int>(c);
    }
    return sum % capacity;
}

int main() {
    int capacity = 10;
    int index = hashKey("CAT", capacity);
    std::cout << index << '\n';
}
```
```java
// Sum character codes, then reduce modulo capacity to obtain a bucket index.
class HashFunctionExample {
    static int hashKey(String key, int capacity) {
        int sum = 0;
        for (int i = 0; i < key.length(); i++) {
            sum += (int) key.charAt(i);
        }
        return sum % capacity;
    }

    public static void main(String[] args) {
        int capacity = 10;
        int index = hashKey("CAT", capacity);
        System.out.println(index);
    }
}
```
```python
# Sum character codes, then reduce modulo capacity to obtain a bucket index.
def hash_key(key, capacity):
    total = sum(ord(c) for c in key)
    return total % capacity

capacity = 10
index = hash_key("CAT", capacity)
print(index)
```

## Remember

- A hash function computes a hash value; the table reduces that value to a bucket index.
- For positive capacity, a non-negative modulo maps hash codes into valid bucket indices.
- A stable hash and equality relation are required while a key is stored; resizing can change its bucket index.

**Practical application:** A hash table can index product records by ID for fast expected lookup without keeping the IDs sorted.

## Summary

Hash tables map keys to array bucket indices using a hash function. With controlled load and well-distributed hashes, table operations have expected `O(1)` probe or bucket work; hashing and comparing variable-length keys also take time. Collisions can make lookup linear in the number of entries.
