# Circular Linked Lists

A linked list normally ends at a null reference. A **circular linked list** connects its last node back to its first, so following links can repeatedly cycle through the same items. This is useful for tasks that take turns, but traversal needs an explicit stopping rule.

## What Is a Circular Linked List?

This lesson uses a **singly circular** list: each node links forward only, and the list maintains both `head` and `tail`. Nodes need not be adjacent in memory. A completed non-empty list satisfies `tail.next == head`; an empty list has no nodes and both end references are `null`.

## Anatomy of a Circular Linked List

```text
head → [12 | next] → [7 | next] → [19 | next] ← tail
         ↑                              │
         └──────────────────────────────┘
```

- **`data`** stores the value. Multiple distinct nodes may contain the same value.
- **`next`** references the next node; the tail's `next` returns to the head.
- **`head`** identifies the first node for a chosen traversal; **`tail`** identifies the last node before returning to `head`.
- **Circular Return Connection:** Following `next` from the tail reaches the head, completing the ring rather than reaching `null`.

### Representation of Special Cases

**Empty List:** Both references are null, and there is no return connection.

```text
head → null       tail → null
```

**Single Node:** Both references identify the same node; its `next` points to itself.

```text
head, tail → [12 | next] ─┐
               ↑          │
               └──────────┘
```

## Traversing a Circular Linked List

If `head` is `null`, stop. Otherwise remember the starting node, visit it, and follow `next` until the current reference returns to **that same node**. A loop that waits for `null` will never terminate on a valid non-empty ring. Compare node identity, not values: in the visualizer two separate nodes can both hold `12`, and the second `12` is not a return to the first.

### One-Lap Traversal Trace

**Goal:** Visit every node once, beginning at `head`.

```text
head → [12] → [7] → [19] ← tail
         ↑             │
         └─────────────┘
```

- **Initial:** Save `start = head` and set `current = start`.
- **Step 1:** Visit `12`; advance to `7`.
- **Step 2:** Visit `7`; advance to `19`.
- **Step 3:** Visit `19`; advance to the original `12` node. `current` is `start`, so stop before visiting it again.
- **Result:** `12 7 19`, exactly one lap. A single node is visited once before its self-link returns to `start`.

## Safe Order of Pointer Updates

Save a successor before overwriting the link that reaches it. For insertion after `a`, set `x.next = a.next` before `a.next = x`; if `a` was `tail`, update `tail = x`. For end changes, repair the return connection as well as the relevant end reference. Unlink a node before releasing it.

The rule `tail.next == head` applies to a **completed** non-empty list. During a sequence of assignments, the ring or the end references can temporarily disagree. For example, after changing the old tail's `next` during a prepend, `head` still refers to the old first node until the next assignment. Keep the necessary node references until the operation is complete.

## Inserting Nodes

### Prepending at the Head

**Goal:** Prepend `9` to `12 → 7 → 19 → 12`.
- **Initial:** `head` is `12`, `tail` is `19`, and `tail.next` is `12`.
- **Step 1:** Create `x` holding `9`; set `x.next = head`.
- **Step 2:** Set `tail.next = x`, then `head = x`.
- **Result:** `9 → 12 → 7 → 19 → 9`; the tail remains `19`.

### Appending at the Tail

**Goal:** Append `9` to `12 → 7 → 19 → 12`.
- **Initial:** `head` is `12` and `tail` is `19`.
- **Step 1:** Create `x`; set `x.next = head`.
- **Step 2:** Set `tail.next = x`, then `tail = x`.
- **Result:** `12 → 7 → 19 → 9 → 12`; `9` is the tail.

### Inserting After a Known Node

**Goal:** Insert `9` after the node `12`.
- **Initial:** `12 → 7 → 19 → 12`; known node `a` is `12`.
- **Step 1:** Create `x` and set `x.next = a.next`, retaining the link to `7`.
- **Step 2:** Set `a.next = x`.
- **Result:** `12 → 9 → 7 → 19 → 12`. If `a` was the tail, also set `tail = x`.

**Empty List Case:** For prepend or append, make `x.next = x` and set both `head` and `tail` to `x`. Inserting after a known node requires an existing node.

## Removing Nodes

### Removing the Head

**Goal:** Remove `12` from `12 → 7 → 19 → 12`.
- **Initial:** Save the old head `12` and its successor `7`.
- **Step 1:** Set `tail.next` to `7`.
- **Step 2:** Set `head` to `7` and release the old head.
- **Result:** `7 → 19 → 7`.

### Removing an Interior Node

**Goal:** Remove `7` when its predecessor `12` is known.
- **Initial:** `12 → 7 → 19 → 12`.
- **Step 1:** Save `target = 12.next`, then set `12.next = target.next`.
- **Step 2:** Release `target`.
- **Result:** `12 → 19 → 12`. Removing after a known predecessor also handles the tail by updating `tail` to the predecessor.

### Removing the Tail

**Goal:** Remove `19` from `12 → 7 → 19 → 12`.
- **Initial:** `tail` identifies `19`, but does not identify its predecessor.
- **Step 1:** Walk from `head` until finding `7`, whose `next` is `tail`.
- **Step 2:** Set `7.next = head`, set `tail = 7`, and release `19`.
- **Result:** `12 → 7 → 12`.

### Removing the Only Node

**Goal:** Remove `12` from a single-node ring.
- **Initial:** `head` and `tail` both point to `12`, whose `next` points to itself.
- **Step 1:** Save the node and set both `head` and `tail` to `null`.
- **Step 2:** Release the saved node.
- **Result:** An empty list. Removal from an already empty list does nothing.

## Time and Auxiliary Space Complexity

- **Traversal:** O(n) time for one lap of n nodes. Search and position access are O(n) in the worst case.
- **Insertion and Removal:** With maintained ends, prepend, append, and head removal take O(1). Insertion or removal after a known predecessor takes O(1) pointer work. Finding that predecessor can take O(n).
- **Tail Removal:** O(n) worst-case time: `tail` identifies the last node but the singly linked node has no `prev`, so its predecessor must be found from `head` before rewiring.
- **Space:** Nodes use O(n) storage. Iterative operations use O(1) auxiliary space; insertion allocates one node.

## Advantages and Trade-offs

Following `next` naturally wraps around without restarting from a separate head reference. Maintaining a tail permits constant-time insertion at either end. However, code must handle the empty and single-node cases and stop traversal by identity; a mistaken null-based loop can run forever. As with other linked lists, links add memory overhead and index access is sequential.

## Practical Applications

Round-robin scheduling can cycle through runnable tasks; a cyclic playlist can continue from the last item to the first. Real systems must also decide how to handle changes while traversing and how to stop the cycle.

## Code Example: Circular Linked List Operations

Each insertion returns the new node. `insertAfter` and `removeAfter` require a node belonging to this list (or `null`, which does nothing). `removeAfter(tail)` removes the head, including the only node of a one-node list. Do not reuse a removed node reference. The demonstrations use these same algorithms and show a duplicate value as well as empty and single-node boundaries.

```pseudocode
// Maintain the ring: the final node links back to the head.
CLASS Node
    data: INTEGER
    next: Node pointer
END CLASS
CLASS List
    head = NULL
    tail = NULL
END CLASS
FUNCTION append(list, value)
    x = NEW Node(value)
    IF list.head == NULL THEN
        x.next = x
        list.head = x
        list.tail = x
    ELSE
        x.next = list.head
        list.tail.next = x
        list.tail = x
    END IF
    RETURN x
END FUNCTION
FUNCTION prepend(list, value)
    IF list.head == NULL THEN RETURN append(list, value) END IF
    x = NEW Node(value)
    x.next = list.head
    list.tail.next = x
    list.head = x
    RETURN x
END FUNCTION
FUNCTION insertAfter(list, a, value)
    IF a == NULL THEN RETURN NULL END IF
    x = NEW Node(value)
    x.next = a.next
    a.next = x
    IF a == list.tail THEN list.tail = x END IF
    RETURN x
END FUNCTION
PROCEDURE removeHead(list)
    IF list.head == NULL THEN RETURN END IF
    old = list.head
    IF list.head == list.tail THEN
        list.head = NULL
        list.tail = NULL
    ELSE
        list.tail.next = old.next
        list.head = old.next
    END IF
    RELEASE old
END PROCEDURE
PROCEDURE removeAfter(list, a)
    IF a == NULL OR list.head == NULL THEN RETURN END IF
    IF a.next == list.head THEN
        removeHead(list)
        RETURN
    END IF
    target = a.next
    a.next = target.next
    IF target == list.tail THEN list.tail = a END IF
    RELEASE target
END PROCEDURE
PROCEDURE removeTail(list)
    IF list.head == NULL THEN RETURN END IF
    IF list.head == list.tail THEN
        removeHead(list)
        RETURN
    END IF
    p = list.head
    WHILE p.next != list.tail DO
        p = p.next
    END WHILE
    removeAfter(list, p)
END PROCEDURE
PROCEDURE traverse(list)
    IF list.head == NULL THEN RETURN END IF
    start = list.head
    PRINT start.data
    current = start.next
    WHILE current != start DO
        PRINT current.data
        current = current.next
    END WHILE
END PROCEDURE
```
```cpp
#include <iostream>

struct Node {
    int data; Node* next = nullptr;
    explicit Node(int value) : data(value) {}
};
class List {
    Node *head = nullptr, *tail = nullptr;
public:
    List() = default;
    List(const List&) = delete;
    List& operator=(const List&) = delete;
    ~List() { while (head) removeHead(); }
    Node* append(int value) {
        Node* x = new Node(value);
        if (!head) { x->next = x; head = tail = x; }
        else { x->next = head; tail->next = x; tail = x; }
        return x;
    }
    Node* prepend(int value) {
        if (!head) return append(value);
        Node* x = new Node(value);
        x->next = head; tail->next = x; head = x;
        return x;
    }
    Node* insertAfter(Node* a, int value) {
        if (!a) return nullptr;
        Node* x = new Node(value);
        x->next = a->next; a->next = x;
        if (a == tail) tail = x;
        return x;
    }
    void removeHead() {
        if (!head) return;
        Node* old = head;
        if (head == tail) head = tail = nullptr;
        else { tail->next = old->next; head = old->next; }
        delete old;
    }
    void removeAfter(Node* a) {
        if (!a || !head) return;
        if (a->next == head) { removeHead(); return; }
        Node* target = a->next;
        a->next = target->next;
        if (target == tail) tail = a;
        delete target;
    }
    void removeTail() {
        if (!head) return;
        if (head == tail) { removeHead(); return; }
        Node* p = head;
        while (p->next != tail) p = p->next;
        removeAfter(p);
    }
    void traverse() const {
        if (head) {
            Node* p = head;
            do { std::cout << p->data << ' '; p = p->next; } while (p != head);
        }
        std::cout << '\n';
    }
};
int main() {
    List list;
    Node* seven = list.append(7);
    Node* twelve = list.prepend(12);
    list.append(19);
    list.insertAfter(twelve, 9);
    list.append(12);       // Distinct node with the same value
    list.traverse();       // Output: 12 9 7 19 12
    list.removeAfter(twelve); // remove interior 9
    list.removeHead();        // remove first 12
    list.removeTail();        // remove last 12
    list.traverse();       // Output: 7 19
    list.removeAfter(seven); // remove tail 19
    list.removeHead();       // remove only node
    list.removeTail();       // empty boundary
    list.traverse();       // Output: (empty line)
}
```
```java
public class CircularLinkedListExample {
    static class Node {
        int data; Node next;
        Node(int value) { data = value; }
    }
    static class List {
        Node head, tail;
        Node append(int value) {
            Node x = new Node(value);
            if (head == null) { x.next = x; head = tail = x; }
            else { x.next = head; tail.next = x; tail = x; }
            return x;
        }
        Node prepend(int value) {
            if (head == null) return append(value);
            Node x = new Node(value);
            x.next = head; tail.next = x; head = x; return x;
        }
        Node insertAfter(Node a, int value) {
            if (a == null) return null;
            Node x = new Node(value); x.next = a.next; a.next = x;
            if (a == tail) tail = x;
            return x;
        }
        void removeHead() {
            if (head == null) return;
            Node old = head;
            if (head == tail) head = tail = null;
            else { tail.next = old.next; head = old.next; }
            old.next = null;
        }
        void removeAfter(Node a) {
            if (a == null || head == null) return;
            if (a.next == head) { removeHead(); return; }
            Node target = a.next; a.next = target.next;
            if (target == tail) tail = a;
            target.next = null;
        }
        void removeTail() {
            if (head == null) return;
            if (head == tail) { removeHead(); return; }
            Node p = head;
            while (p.next != tail) p = p.next;
            removeAfter(p);
        }
        void traverse() {
            if (head != null) {
                Node p = head;
                do { System.out.print(p.data + " "); p = p.next; } while (p != head);
            }
            System.out.println();
        }
    }
    public static void main(String[] args) {
        List list = new List();
        Node seven = list.append(7), twelve = list.prepend(12);
        list.append(19); list.insertAfter(twelve, 9); list.append(12);
        list.traverse(); // Output: 12 9 7 19 12
        list.removeAfter(twelve); list.removeHead(); list.removeTail();
        list.traverse(); // Output: 7 19
        list.removeAfter(seven); list.removeHead(); list.removeTail();
        list.traverse(); // Output: (empty line)
    }
}
```
```python
class Node:
    def __init__(self, value):
        self.data = value
        self.next = None

class List:
    def __init__(self):
        self.head = self.tail = None

    def append(self, value):
        x = Node(value)
        if self.head is None:
            x.next = x
            self.head = self.tail = x
        else:
            x.next = self.head
            self.tail.next = x
            self.tail = x
        return x

    def prepend(self, value):
        if self.head is None:
            return self.append(value)
        x = Node(value)
        x.next = self.head
        self.tail.next = x
        self.head = x
        return x

    def insert_after(self, a, value):
        if a is None:
            return None
        x = Node(value)
        x.next = a.next
        a.next = x
        if a is self.tail:
            self.tail = x
        return x

    def remove_head(self):
        if self.head is None:
            return
        old = self.head
        if self.head is self.tail:
            self.head = self.tail = None
        else:
            self.tail.next = old.next
            self.head = old.next
        old.next = None

    def remove_after(self, a):
        if a is None or self.head is None:
            return
        if a.next is self.head:
            self.remove_head()
            return
        target = a.next
        a.next = target.next
        if target is self.tail:
            self.tail = a
        target.next = None

    def remove_tail(self):
        if self.head is None:
            return
        if self.head is self.tail:
            self.remove_head()
            return
        p = self.head
        while p.next is not self.tail:
            p = p.next
        self.remove_after(p)

    def traverse(self):
        if self.head is not None:
            current = self.head
            while True:
                print(current.data, end=" ")
                current = current.next
                if current is self.head:
                    break
        print()

linked = List()
seven = linked.append(7)
twelve = linked.prepend(12)
linked.append(19); linked.insert_after(twelve, 9); linked.append(12)
linked.traverse()  # Output: 12 9 7 19 12
linked.remove_after(twelve); linked.remove_head(); linked.remove_tail()
linked.traverse()  # Output: 7 19
linked.remove_after(seven); linked.remove_head(); linked.remove_tail()
linked.traverse()  # Output: (empty line)
```

## Summary

A singly circular list links its tail back to its head; its only node, if present alone, links to itself. Traverse one lap by comparing node identity with the starting node, not by waiting for `null` or comparing values. Update the return link and both end references at boundaries. With a maintained tail, end insertion and head removal are O(1), but tail removal still takes O(n) when its predecessor must be found.
