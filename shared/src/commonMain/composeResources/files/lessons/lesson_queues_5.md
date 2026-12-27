# Double-Ended Queues (Deque)

A **double-ended queue**, or deque, permits insertion, removal, and inspection at both the **front** and **rear**. A stack adds and removes at one end; a queue adds at the rear and removes at the front; a deque supports both ends.

## Key Concepts

- `insertFront` and `insertRear` add at either end.
- `removeFront` and `removeRear` remove and return the corresponding item.
- `peekFront` and `peekRear` inspect without removal.
- Empty removals are underflow; a fixed-capacity deque rejects insertion when full (overflow).

## Circular-array deque

Use a fixed array of five slots, `frontIndex`, and `size`. Initially `frontIndex = 0` and `size = 0`. When empty, frontIndex is an internal position, not an occupied front. When nonempty, the last occupied rear is `(frontIndex + size - 1) mod capacity`. The **next rear insertion position** is `(frontIndex + size) mod capacity`, matching the circular queue convention. Empty means `size == 0`; full means `size == capacity`, even though next rear can coincide with front in both cases.

Insert front at `(frontIndex - 1 + capacity) mod capacity`, then set frontIndex to that position. Insert rear at `(frontIndex + size) mod capacity`. Remove front from frontIndex and advance it using `(frontIndex + 1) mod capacity`. Remove rear from `(frontIndex + size - 1) mod capacity`. Adjust size after each successful insertion or removal. On removing the final item, size becomes zero and no occupied rear exists. A failed operation or peek leaves the state unchanged.

## Guided trace

| Operation | Physical slots 0–4 | Logical order (front → rear) | Front index | Rear index | Next rear | Size |
|---|---|---|---:|---:|---:|---:|
| start | `[–, –, –, –, –]` | `[]` | 0 | none | 0 | 0 |
| insert front A | `[–, –, –, –, A]` | `[A]` | 4 | 4 | 0 | 1 |
| insert rear B | `[B, –, –, –, A]` | `[A, B]` | 4 | 0 | 1 | 2 |
| insert front C | `[B, –, –, C, A]` | `[C, A, B]` | 3 | 0 | 1 | 3 |
| remove rear | `[–, –, –, C, A]` | `[C, A]` | 3 | 4 | 0 | 2 |

The first insertion wraps front backward from 0 to 4; inserting B wraps rear forward from 4 to 0. Logical order is independent of physical slot order.

### Code Example

The examples insert A at the front, B at the rear, inspect both ends, then remove both. They print `A B A B`.

```pseudocode
create(capacity):
    if capacity <= 0: error "capacity must be positive"
    data = array[capacity]; front = 0; size = 0
insertFront(x):
    if size == capacity: error "full"
    front = (front - 1 + capacity) mod capacity
    data[front] = x; size = size + 1
insertRear(x):
    if size == capacity: error "full"
    data[(front + size) mod capacity] = x; size = size + 1
removeFront():
    if size == 0: error "empty"
    x = data[front]; data[front] = empty
    front = (front + 1) mod capacity; size = size - 1; return x
removeRear():
    if size == 0: error "empty"
    i = (front + size - 1) mod capacity; x = data[i]; data[i] = empty
    size = size - 1; return x
peekFront():
    if size == 0: error "empty"
    return data[front]
peekRear():
    if size == 0: error "empty"
    return data[(front + size - 1) mod capacity]

create(5)
insertFront("A"); insertRear("B")
print(peekFront(), peekRear(), removeFront(), removeRear()) // A B A B
```
```cpp
// Use both ends of the deque; inspect before removing an item.
#include <deque>
#include <iostream>
int main() {
    std::deque<char> d; d.push_front('A'); d.push_back('B');
    std::cout << d.front() << ' ' << d.back() << ' ';
    std::cout << d.front() << ' '; d.pop_front();
    std::cout << d.back(); d.pop_back();
}
```
```java
// Use both ends of the deque; inspect before removing an item.
import java.util.ArrayDeque;
class DequeExample {
    public static void main(String[] args) {
        ArrayDeque<String> d = new ArrayDeque<>();
        d.addFirst("A"); d.addLast("B");
        System.out.print(d.peekFirst() + " " + d.peekLast() + " ");
        System.out.print(d.removeFirst() + " " + d.removeLast());
    }
}
```
```python
# Use both ends of the deque; inspect before removing an item.
from collections import deque
d = deque()
d.appendleft("A"); d.append("B")
print(d[0], d[-1], d.popleft(), d.pop())
```

The `error` statements terminate the operation immediately, before any state changes. The library examples use nonempty deques; their empty and capacity behavior depends on the API and is not necessarily the fixed-capacity policy above.

## Complexity and applications

With a fixed circular array, all six end operations are `O(1)` and allocated storage is `O(capacity)`. Dynamically resizing arrays may take `O(n)` on a resize, with amortized costs depending on the implementation. A doubly linked deque with maintained references to both endpoints also supports each end operation in `O(1)` and uses `O(n)` space. Its previous and next links let either endpoint be connected or detached directly, while the front and rear references are updated without a scan. Deques are useful for sliding-window algorithms, undo histories, and scheduling work at either end.

## Summary

A deque extends the queue interface to both ends. Circular indices reuse fixed storage; size distinguishes empty and full states, and logical order remains front to rear across wrap-around.
