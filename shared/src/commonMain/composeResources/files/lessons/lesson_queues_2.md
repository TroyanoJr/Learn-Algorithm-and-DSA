# Queue Operations and Complexity

The queue interface centers on adding at one end and removing at the other. `enqueue(x)` adds `x` at the rear, `dequeue()` removes and returns the front item, and `front()` (often named `peek()`) reads the front without removing it. `isEmpty()` and `size()` report queue state.

## Key Concepts

- Enqueue and dequeue preserve FIFO order.
- `dequeue` and `front` require a non-empty queue; a fixed-capacity queue may reject enqueue when full.
- With a linked queue or a fixed circular array tracking front and size, enqueue, dequeue, and front are O(1) when the operation is allowed. A resizable array can copy elements during growth.

## Operations and edge cases

A dequeue from an empty queue is **underflow**. A fixed-size buffer may also be full when enqueue is attempted; it should report overflow or apply a documented policy. A plain array that shifts items after each dequeue takes O(n), so efficient array queues advance a front index or use a circular buffer.

### Code Example

Each implementation enqueues 7 and 4, checks the front, and removes 7. Empty behavior varies by API and is handled before access.

```pseudocode
// Read the front first, then remove that same value.
enqueue(queue, value): add value at rear
dequeue(queue):
    if isEmpty(queue): report underflow
    value = front item
    remove front item
    return value
front(queue):
    if isEmpty(queue): report empty
    return front item

// Input: enqueue 7, then 4.
// Peek = 7; dequeue = 7; new front = 4.
```
```cpp
// Read the front first, then remove that same value.
#include <queue>
#include <stdexcept>
std::queue<int> values;
values.push(7); values.push(4);
if (values.empty()) throw std::underflow_error("empty queue");
int observed = values.front();
int removed = values.front(); values.pop();

// Input: enqueue 7, then 4.
// Peek = 7; dequeue = 7; new front = 4.
```
```java
import java.util.ArrayDeque;
import java.util.Queue;
Queue<Integer> values = new ArrayDeque<>();
values.add(7); values.add(4);
Integer observed = values.peek();
Integer removed = values.poll(); // null if empty

// Input: enqueue 7, then 4.
// Peek = 7; dequeue = 7; new front = 4.
```
```python
# Read the front first, then remove that same value.
from collections import deque
values = deque([7, 4])
if not values:
    raise IndexError("empty queue")
observed = values[0]
removed = values.popleft()

# Input: enqueue 7, then 4.
# Peek = 7; dequeue = 7; new front = 4.
```

## Complexity

For a fixed circular array with free capacity or a linked queue with direct end references, enqueue and dequeue take **O(1)** time; front, isEmpty, and size are also O(1) when their state is maintained. A resizable array may occasionally copy O(n) items when it grows. In a circular array, indices wrap rather than shifting elements. In a linked queue, a rear pointer makes insertion O(1) and a front pointer makes removal O(1). Without these maintained positions, traversal or shifting can make an operation O(n).

A linked queue stores n nodes using **O(n)** space. A fixed-capacity circular array allocates **O(capacity)** space even when fewer items are present.

**Input and result:** enqueue 7 then 4. Inspecting the front gives 7 without removal; dequeue returns 7 and leaves 4 at the front. The stored variables demonstrate the operation without printing.

**Practical application:** A customer-service queue can inspect the next ticket without removing it, then dequeue it when service starts.

## Summary

Efficient queues maintain both ends. Enqueue, dequeue, and front are O(1) with a fixed circular array or linked queue under the conditions above; empty and full behavior must be defined.
