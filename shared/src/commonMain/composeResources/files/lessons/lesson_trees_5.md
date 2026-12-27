# Balanced Search Trees and AVL Rotations

An ordinary BST can become a chain when keys arrive in sorted order, making a search take O(n) time. An AVL tree restores balance after updates: at every node the heights of its left and right subtrees differ by at most one. Define the **balance factor** as left height minus right height, with an empty subtree height of 0. A leaf has height 1.

## Detect and Repair Imbalance

After insertion, a factor of +2 or −2 signals an imbalance. Rotations preserve the keys and their inorder ordering, while reconnecting the transferred subtree. The four insertion cases are:

| Case | Example insertion order | Repair |
| --- | --- | --- |
| LL | 30, 20, 10 | Right rotation at 30 |
| RR | 10, 20, 30 | Left rotation at 10 |
| LR | 30, 10, 20 | Left at 10, then right at 30 |
| RL | 10, 30, 20 | Right at 30, then left at 10 |

For each example the final root is 20, with children 10 and 30; the height changes from 3 to 2. In a double rotation the intermediate tree may remain unbalanced until the second rotation. Heights must be refreshed from children after each rotation. AVL height is O(log n), so search, insertion and deletion take O(log n) worst-case time. This recursive insertion uses O(log n) auxiliary call-stack space for a valid AVL tree. The example uses strict keys: duplicates are ignored. These operation bounds assume cached node heights, as in the code below. The teaching trace instead recomputes heights in its small immutable snapshots to show the rotations.

## Code Example: AVL Insertion

```pseudocode
insert(node, key):
    if node is null: return new node(key)
    if key < node.key: node.left = insert(node.left, key)
    else if key > node.key: node.right = insert(node.right, key)
    else: return node
    refresh node.height
    if balance(node) > 1:
        if balance(node.left) < 0: node.left = rotateLeft(node.left)
        return rotateRight(node)
    if balance(node) < -1:
        if balance(node.right) > 0: node.right = rotateRight(node.right)
        return rotateLeft(node)
    return node
// Input: insert 30, 10, 20 (LR case).
// Result: root 20, left 10, right 30; height 2.
```

The following complete examples insert the LR sequence and print root `20`. Each rotation refreshes the old root before the new root.

```cpp
#include <algorithm>
#include <initializer_list>
#include <iostream>
struct Node { int key, h = 1; Node *l = nullptr, *r = nullptr; explicit Node(int k): key(k) {} };
int height(Node* n) { return n ? n->h : 0; }
void refresh(Node* n) { n->h = 1 + std::max(height(n->l), height(n->r)); }
int balance(Node* n) { return height(n->l) - height(n->r); }
Node* right(Node* n) { Node* x = n->l; n->l = x->r; x->r = n; refresh(n); refresh(x); return x; }
Node* left(Node* n) { Node* x = n->r; n->r = x->l; x->l = n; refresh(n); refresh(x); return x; }
Node* insert(Node* n, int k) {
    if (!n) return new Node(k);
    if (k < n->key) n->l = insert(n->l, k);
    else if (k > n->key) n->r = insert(n->r, k);
    else return n;
    refresh(n);
    if (balance(n) > 1) { if (balance(n->l) < 0) n->l = left(n->l); return right(n); }
    if (balance(n) < -1) { if (balance(n->r) > 0) n->r = right(n->r); return left(n); }
    return n;
}
void clear(Node* n) { if (n) { clear(n->l); clear(n->r); delete n; } }
int main() { Node* root = nullptr; for (int k : {30, 10, 20}) root = insert(root, k); std::cout << root->key; clear(root); }
// Input: insert 30, 10, 20 (LR case).
// Result: root 20, left 10, right 30; height 2.
```

```java
class AvlExample {
    static class Node { int key, h = 1; Node l, r; Node(int k) { key = k; } }
    static int height(Node n) { return n == null ? 0 : n.h; }
    static void refresh(Node n) { n.h = 1 + Math.max(height(n.l), height(n.r)); }
    static int balance(Node n) { return height(n.l) - height(n.r); }
    static Node right(Node n) { Node x = n.l; n.l = x.r; x.r = n; refresh(n); refresh(x); return x; }
    static Node left(Node n) { Node x = n.r; n.r = x.l; x.l = n; refresh(n); refresh(x); return x; }
    static Node insert(Node n, int k) {
        if (n == null) return new Node(k);
        if (k < n.key) n.l = insert(n.l, k);
        else if (k > n.key) n.r = insert(n.r, k);
        else return n;
        refresh(n);
        if (balance(n) > 1) { if (balance(n.l) < 0) n.l = left(n.l); return right(n); }
        if (balance(n) < -1) { if (balance(n.r) > 0) n.r = right(n.r); return left(n); }
        return n;
    }
    public static void main(String[] args) {
        Node root = null; for (int k : new int[]{30, 10, 20}) root = insert(root, k);
        System.out.println(root.key);
    }
}
// Input: insert 30, 10, 20 (LR case).
// Result: root 20, left 10, right 30; height 2.
```

```python
class Node:
    def __init__(self, key):
        self.key, self.h, self.left, self.right = key, 1, None, None

def height(n): return n.h if n else 0
def refresh(n): n.h = 1 + max(height(n.left), height(n.right))
def balance(n): return height(n.left) - height(n.right)
def right(n):
    x = n.left
    n.left, x.right = x.right, n
    refresh(n); refresh(x)
    return x
def left(n):
    x = n.right
    n.right, x.left = x.left, n
    refresh(n); refresh(x)
    return x
def insert(n, key):
    if n is None: return Node(key)
    if key < n.key: n.left = insert(n.left, key)
    elif key > n.key: n.right = insert(n.right, key)
    else: return n
    refresh(n)
    if balance(n) > 1:
        if balance(n.left) < 0: n.left = left(n.left)
        return right(n)
    if balance(n) < -1:
        if balance(n.right) > 0: n.right = right(n.right)
        return left(n)
    return n

root = None
for key in [30, 10, 20]: root = insert(root, key)
print(root.key)
# Input: insert 30, 10, 20 (LR case).
# Result: root 20, left 10, right 30; height 2.
```

**Practical application:** A contact list receives names in alphabetical order. A plain BST can become a chain; AVL rotations keep the search tree shallow so finding a name remains efficient. (Use a unique sortable key for each contact.)
