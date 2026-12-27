# Doubly Linked Lists

A singly linked list connects each node to its successor. A **doubly linked list** adds a link in the opposite direction, making it possible to walk backward as well as forward. This is useful when a program must move between neighboring items in both directions or remove a node it already knows.

## What Is a Doubly Linked List?

This lesson uses a non-circular doubly linked list. Each node stores a value and references to its predecessor and successor. The presented implementation maintains references to both ends. Nodes are allocated individually and need not occupy adjacent memory locations; links determine their order.

## Anatomy of a Doubly Linked List

```text
                head                                  tail
                 ↓                                     ↓
null ← [prev | 12 | next] ⇄ [prev | 7 | next] ⇄ [prev | 19 | next] → null
```

- **`prev`** points to the preceding node, or `null` at the head.
- **`data`** holds the node's value; it does not identify the node. Different nodes can store the same value.
- **`next`** points to the following node, or `null` at the tail.
- **`head`** refers to the first node; **`tail`** refers to the last.
- **Reciprocal Links:** For adjacent nodes `a` and `b`, `a.next == b` and `b.prev == a`. In a completed non-empty list, `head.prev == null` and `tail.next == null`.

### Representation of Special Cases

**Empty List:** Both end references are `null`.

```text
head → null       tail → null
```

**Single Node:** Both ends refer to the same node; both outward links are `null`.

```text
              head, tail
                  ↓
null ← [prev | 12 | next] → null
```

## Forward and Backward Traversal

Start at `head` and follow `next` for forward traversal. Start at `tail` and follow `prev` for backward traversal. Visit each node before advancing and stop at `null`; an empty list has nothing to visit.

### Forward Traversal Trace

**Goal:** Visit `12`, `7`, and `19` from head to tail.
- **Initial:** `current = head`, the node containing `12`.
- **Step 1:** Visit `12`; follow `next` to `7`.
- **Step 2:** Visit `7`; follow `next` to `19`.
- **Step 3:** Visit `19`; follow `next` to `null` and stop.
- **Result:** `12 7 19`.

### Backward Traversal Trace

**Goal:** Visit the same nodes from tail to head.
- **Initial:** `current = tail`, the node containing `19`.
- **Step 1:** Visit `19`; follow `prev` to `7`.
- **Step 2:** Visit `7`; follow `prev` to `12`.
- **Step 3:** Visit `12`; follow `prev` to `null` and stop.
- **Result:** `19 7 12`.

## Safe Order of Pointer Updates

Save any neighbor needed before overwriting a link. To insert `x` after known node `a`, save `b = a.next`, set `x.prev = a` and `x.next = b`, repair `b.prev` if `b` exists (otherwise update `tail`), then set `a.next = x`. To unlink a known node, connect its two neighbors to each other, substituting an end reference when a neighbor is absent.

The invariants above describe a **completed** list. During an update they can temporarily be false: after `b.prev = x` and before `a.next = x`, the two directions disagree. Keep the necessary references until all updates are complete, and release a removed node only afterward.

## Inserting Nodes

### Inserting at the Head

**Goal:** Prepend `9` to `12 ⇄ 7 ⇄ 19`.
- **Initial:** `head` is `12` and `tail` is `19`.
- **Step 1:** Create `x` with data `9`; set `x.next = head`.
- **Step 2:** Set the old head's `prev = x`, then set `head = x`.
- **Result:** `null ← 9 ⇄ 12 ⇄ 7 ⇄ 19 → null`.

If the list was empty, set both `head` and `tail` to `x`; its links remain `null`.

### Inserting After a Known Node

**Goal:** Insert `9` after node `12`.
- **Initial:** `12 ⇄ 7 ⇄ 19`; `a` is the node `12`, and `b = a.next` is `7`.
- **Step 1:** Create `x` and set `x.prev = a`, `x.next = b`.
- **Step 2:** Set `b.prev = x`, then `a.next = x`.
- **Result:** `12 ⇄ 9 ⇄ 7 ⇄ 19`. If `a` was the tail, set `tail = x` instead of updating `b.prev`.

### Inserting at the Tail

**Goal:** Append `9` to `12 ⇄ 7 ⇄ 19`.
- **Initial:** `tail` points to `19`.
- **Step 1:** Create `x`, set `x.prev = tail`, and leave `x.next = null`.
- **Step 2:** Set the old `tail.next = x`, then `tail = x`.
- **Result:** `12 ⇄ 7 ⇄ 19 ⇄ 9`. For an empty list, set both ends to `x`.

## Removing Nodes

The examples remove a known node. A null target is ignored; a non-null target must belong to the list. Once removed, a node reference must not be used again in C++.

### Removing the Head

**Goal:** Remove `12` from `12 ⇄ 7 ⇄ 19`.
- **Initial:** Save the old head `12`.
- **Step 1:** Set `head` to its successor `7`.
- **Step 2:** Set `head.prev = null` and release the old head.
- **Result:** `null ← 7 ⇄ 19 → null`; `tail` remains `19`.

### Removing an Interior Node

**Goal:** Remove the known node `7`.
- **Initial:** `12 ⇄ 7 ⇄ 19`.
- **Step 1:** Set `7.prev.next = 7.next`, connecting `12` to `19` forward.
- **Step 2:** Set `7.next.prev = 7.prev`, connecting `19` to `12` backward; release `7`.
- **Result:** `12 ⇄ 19`.

### Removing the Tail

**Goal:** Remove `19` from `12 ⇄ 7 ⇄ 19`.
- **Initial:** Save the old tail `19`.
- **Step 1:** Set `tail` to its predecessor `7`.
- **Step 2:** Set `tail.next = null` and release the old tail.
- **Result:** `null ← 12 ⇄ 7 → null`.

**Boundary Cases:** Removing from an empty list does nothing. When removing the only node, neither neighbor exists, so set both `head` and `tail` to `null` before releasing it.

## Time and Auxiliary Space Complexity

- **Traversal:** O(n) time for n nodes in either direction.
- **Search and Position Access:** O(n) worst-case time to find a value or reach an index; even walking from the closer end remains O(n) in the worst case.
- **Insertion and Removal:** Head and tail insertion and removal, insertion after a known node, and unlinking a known node take O(1) pointer work. Finding a node first may take O(n), so search followed by removal is O(n) worst case.
- **Space:** The nodes occupy O(n) storage. Iterative traversal and pointer updates use O(1) auxiliary space; one new node is allocated per insertion.

## Advantages and Trade-offs

Backward traversal and O(1) removal of a known node are useful advantages over a singly linked list without predecessor access. Each node stores two references instead of one, increasing memory overhead, and updates must maintain both directions and the end references. Like other linked lists, it lacks array-style O(1) indexing and its nodes need not be cache-adjacent.

## Practical Applications

A browser history or undo/redo sequence can move backward and forward. A deque can operate at both ends, while an LRU cache can use a separate lookup table to find a node and then move or unlink it in O(1) pointer work.

## Code Example: Doubly Linked List Operations

The examples own their nodes and return a reference to each inserted node. `insertAfter` and `remove` require a node from this list (or `null`, which does nothing). Do not retain a removed node for later operations. The same demonstration exercises both ends, an interior node, both traversal directions, and the empty boundary.

```pseudocode
// Update both directions of each affected link to preserve the list.
CLASS Node
    data: INTEGER
    prev, next: Node pointer
END CLASS
CLASS List
    head = NULL
    tail = NULL
END CLASS

FUNCTION prepend(list, value)
    x = NEW Node(value)
    x.prev = NULL
    x.next = list.head
    IF list.head != NULL THEN list.head.prev = x ELSE list.tail = x END IF
    list.head = x
    RETURN x
END FUNCTION
FUNCTION append(list, value)
    x = NEW Node(value)
    x.next = NULL
    x.prev = list.tail
    IF list.tail != NULL THEN list.tail.next = x ELSE list.head = x END IF
    list.tail = x
    RETURN x
END FUNCTION
FUNCTION insertAfter(list, a, value)
    IF a == NULL THEN RETURN NULL END IF
    x = NEW Node(value)
    x.prev = a
    x.next = a.next
    IF a.next != NULL THEN a.next.prev = x ELSE list.tail = x END IF
    a.next = x
    RETURN x
END FUNCTION
PROCEDURE remove(list, x)
    IF x == NULL THEN RETURN END IF
    IF x.prev != NULL THEN x.prev.next = x.next ELSE list.head = x.next END IF
    IF x.next != NULL THEN x.next.prev = x.prev ELSE list.tail = x.prev END IF
    RELEASE x
END PROCEDURE
PROCEDURE traverse(list, backward)
    IF backward THEN current = list.tail ELSE current = list.head END IF
    WHILE current != NULL DO
        PRINT current.data
        IF backward THEN current = current.prev ELSE current = current.next END IF
    END WHILE
END PROCEDURE
```
```cpp
#include <iostream>

struct Node {
    int data;
    Node *prev = nullptr, *next = nullptr;
    explicit Node(int value) : data(value) {}
};
class List {
    Node *head = nullptr, *tail = nullptr;
public:
    List() = default;
    List(const List&) = delete;
    List& operator=(const List&) = delete;
    ~List() { while (head) remove(head); }
    Node* prepend(int value) {
        Node* x = new Node(value);
        x->next = head;
        if (head) head->prev = x; else tail = x;
        head = x;
        return x;
    }
    Node* append(int value) {
        Node* x = new Node(value);
        x->prev = tail;
        if (tail) tail->next = x; else head = x;
        tail = x;
        return x;
    }
    Node* insertAfter(Node* a, int value) {
        if (!a) return nullptr;
        Node* x = new Node(value);
        x->prev = a; x->next = a->next;
        if (a->next) a->next->prev = x; else tail = x;
        a->next = x;
        return x;
    }
    void remove(Node* x) {
        if (!x) return;
        if (x->prev) x->prev->next = x->next; else head = x->next;
        if (x->next) x->next->prev = x->prev; else tail = x->prev;
        delete x;
    }
    void traverse(bool backward = false) const {
        for (Node* p = backward ? tail : head; p; p = backward ? p->prev : p->next)
            std::cout << p->data << ' ';
        std::cout << '\n';
    }
};
int main() {
    List list;
    Node* seven = list.append(7);
    Node* twelve = list.prepend(12);
    Node* nineteen = list.append(19);
    Node* nine = list.insertAfter(twelve, 9);
    list.traverse();       // Output: 12 9 7 19
    list.traverse(true);   // Output: 19 7 9 12
    list.remove(nine);     // interior
    list.remove(twelve);   // head
    list.remove(nineteen); // tail
    list.traverse();       // Output: 7
    list.remove(seven);    // only node
    list.remove(nullptr);  // empty boundary
    list.traverse();       // Output: (empty line)
}
```
```java
public class DoublyLinkedListExample {
    static class Node {
        int data; Node prev, next;
        Node(int value) { data = value; }
    }
    static class List {
        Node head, tail;
        Node prepend(int value) {
            Node x = new Node(value); x.next = head;
            if (head != null) head.prev = x; else tail = x;
            head = x; return x;
        }
        Node append(int value) {
            Node x = new Node(value); x.prev = tail;
            if (tail != null) tail.next = x; else head = x;
            tail = x; return x;
        }
        Node insertAfter(Node a, int value) {
            if (a == null) return null;
            Node x = new Node(value); x.prev = a; x.next = a.next;
            if (a.next != null) a.next.prev = x; else tail = x;
            a.next = x; return x;
        }
        void remove(Node x) {
            if (x == null) return;
            if (x.prev != null) x.prev.next = x.next; else head = x.next;
            if (x.next != null) x.next.prev = x.prev; else tail = x.prev;
            x.prev = x.next = null;
        }
        void traverse(boolean backward) {
            for (Node p = backward ? tail : head; p != null; p = backward ? p.prev : p.next)
                System.out.print(p.data + " ");
            System.out.println();
        }
    }
    public static void main(String[] args) {
        List list = new List();
        Node seven = list.append(7), twelve = list.prepend(12), nineteen = list.append(19);
        Node nine = list.insertAfter(twelve, 9);
        list.traverse(false); // Output: 12 9 7 19
        list.traverse(true);  // Output: 19 7 9 12
        list.remove(nine); list.remove(twelve); list.remove(nineteen);
        list.traverse(false); // Output: 7
        list.remove(seven); list.remove(null);
        list.traverse(false); // Output: (empty line)
    }
}
```
```python
class Node:
    def __init__(self, value):
        self.data = value
        self.prev = self.next = None

class List:
    def __init__(self):
        self.head = self.tail = None

    def prepend(self, value):
        x = Node(value)
        x.next = self.head
        if self.head is not None:
            self.head.prev = x
        else:
            self.tail = x
        self.head = x
        return x

    def append(self, value):
        x = Node(value)
        x.prev = self.tail
        if self.tail is not None:
            self.tail.next = x
        else:
            self.head = x
        self.tail = x
        return x

    def insert_after(self, a, value):
        if a is None:
            return None
        x = Node(value)
        x.prev, x.next = a, a.next
        if a.next is not None:
            a.next.prev = x
        else:
            self.tail = x
        a.next = x
        return x

    def remove(self, x):
        if x is None:
            return
        if x.prev is not None:
            x.prev.next = x.next
        else:
            self.head = x.next
        if x.next is not None:
            x.next.prev = x.prev
        else:
            self.tail = x.prev
        x.prev = x.next = None

    def traverse(self, backward=False):
        current = self.tail if backward else self.head
        while current is not None:
            print(current.data, end=" ")
            current = current.prev if backward else current.next
        print()

linked = List()
seven = linked.append(7)
twelve = linked.prepend(12)
nineteen = linked.append(19)
nine = linked.insert_after(twelve, 9)
linked.traverse()      # Output: 12 9 7 19
linked.traverse(True)  # Output: 19 7 9 12
linked.remove(nine); linked.remove(twelve); linked.remove(nineteen)
linked.traverse()      # Output: 7
linked.remove(seven); linked.remove(None)
linked.traverse()      # Output: (empty line)
```

## Summary

A doubly linked list connects each node to its neighbors in both directions. A completed list has reciprocal links, a null `head.prev`, and a null `tail.next`; both ends are null when empty. Maintain those conditions after each operation, including single-node cases. Traversal and search take O(n), while rewiring a known node or an end takes O(1), at the cost of an extra reference per node.
