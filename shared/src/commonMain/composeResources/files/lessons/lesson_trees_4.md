# Binary Search Tree Operations, Complexity, and Trade-offs

A **Binary Search Tree (BST)** organizes data for efficient searching, insertion, and deletion. Understanding its time complexity requires examining how tree shape (balanced versus skewed) affects height.

## Core BST Operations

1. **Search**: Compare target key with current node. If equal, found. If target < current node, search left subtree. If target > current node, search right subtree.
2. **Insertion**: Similar to search, traverse down left or right branches until reaching a null reference, then create and attach the new node.
3. **Deletion — Case 1 (leaf node)**: Remove the node directly by setting its parent's child reference to null.
4. **Deletion — Case 2 (node with one child)**: Bypass the node by linking its parent directly to its single child.
5. **Deletion — Case 3 (node with two children)**: Find the **in-order successor** (the minimum value in the right subtree) or in-order predecessor, copy its value into the node, then delete the successor or predecessor node used.

## Time and Space Complexity

- **Search (`search`)** — Logarithmic-height tree: O(log N); worst case (skewed): O(N). A logarithmic-height tree bounds the path length; a skewed tree can degenerate into a linear chain.
- **Insertion (`insert`)** — Logarithmic-height tree: O(log N); worst case (skewed): O(N). It traverses down one path from root to a leaf.
- **Deletion (`remove`)** — Logarithmic-height tree: O(log N); worst case (skewed): O(N). It finds the node and handles child restructuring.

For a tree of height h in edges, search, insertion, and deletion take O(h + 1) time along a path, including successor or predecessor search. This is O(log N) in a logarithmic-height tree and O(N) in a skewed tree; an arbitrary unbalanced BST has no logarithmic guarantee. Recursive implementations use O(h + 1) call-stack space, while iterative search uses O(1) auxiliary space. Empty searches return null; deleting the root updates the root reference. The strict-key insertion in the preceding lesson ignores duplicates.

## Balanced vs. Skewed Trees

- **Balanced BST**: Has height H = O(log N), so operations run efficiently in O(log N) time. Balance rules differ: AVL trees require the left and right subtree heights at each node to differ by at most 1, while Red-Black trees use color and black-height rules to keep overall height logarithmic without requiring that same one-level difference.
- **Skewed BST**: If distinct keys are inserted in strictly increasing order (e.g. 1, 2, 3, 4, 5) into an initially empty, ordinary BST without rebalancing, every new node attaches as the right child of the previous node, forming a straight chain. Strictly decreasing insertion produces a left-child chain. For N >= 1 the chain has height N - 1 in edges, and worst-case operations take O(N) time. Self-balancing trees (such as AVL trees or Red-Black trees) solve this by rotating nodes automatically.

### Code Example: BST Search Operation

The following code searches for a key in a Binary Search Tree recursively.

```pseudocode
// Use the BST ordering to choose just one subtree at each step.
function search(node, target)
    if node == null or node.val == target then
        return node
    end if
    if target < node.val then
        return search(node.left, target)
    else
        return search(node.right, target)
    end if
end function
```
```cpp
// Use the BST ordering to choose just one subtree at each step.
#include <iostream>

struct BSTNode {
    int val;
    BSTNode* left;
    BSTNode* right;
    BSTNode(int v) : val(v), left(nullptr), right(nullptr) {}
};

BSTNode* search(BSTNode* node, int target) {
    if (node == nullptr || node->val == target) {
        return node;
    }
    if (target < node->val) {
        return search(node->left, target);
    } else {
        return search(node->right, target);
    }
}

int main() {
    BSTNode* root = new BSTNode(10);
    root->left = new BSTNode(5);
    root->right = new BSTNode(15);
    BSTNode* found = search(root, 5);
    if (found != nullptr) {
        std::cout << "Found: " << found->val << '\n';
    }
}
```
```java
// Use the BST ordering to choose just one subtree at each step.
class BSTNode {
    int val;
    BSTNode left;
    BSTNode right;
    BSTNode(int val) { this.val = val; }
}

class BSTSearch {
    static BSTNode search(BSTNode node, int target) {
        if (node == null || node.val == target) {
            return node;
        }
        if (target < node.val) {
            return search(node.left, target);
        } else {
            return search(node.right, target);
        }
    }

    public static void main(String[] args) {
        BSTNode root = new BSTNode(10);
        root.left = new BSTNode(5);
        root.right = new BSTNode(15);
        BSTNode found = search(root, 5);
        if (found != null) {
            System.out.println("Found: " + found.val);
        }
    }
}
```
```python
# Use the BST ordering to choose just one subtree at each step.
class BSTNode:
    def __init__(self, val):
        self.val = val
        self.left = None
        self.right = None

def search(node, target):
    if node is None or node.val == target:
        return node
    if target < node.val:
        return search(node.left, target)
    else:
        return search(node.right, target)

root = BSTNode(10)
root.left = BSTNode(5)
root.right = BSTNode(15)
found = search(root, 5)
if found:
    print(f"Found: {found.val}")
```

### Code Example: BST Deletion

Return the possibly changed subtree root to the caller, including when deleting the root. A missing key leaves the tree unchanged. With two children, replace the key with the minimum in the right subtree, then remove that successor. Strict keys remain unique.

```pseudocode
function remove(node, key)
    if node == null: return null
    if key < node.val: node.left = remove(node.left, key)
    else if key > node.val: node.right = remove(node.right, key)
    else if node.left == null: return node.right
    else if node.right == null: return node.left
    else
        successor = node.right
        while successor.left != null: successor = successor.left
        node.val = successor.val
        node.right = remove(node.right, successor.val)
    return node
```

```cpp
#include <iostream>
struct Node {
    int val;
    Node *left = nullptr, *right = nullptr;
    explicit Node(int v) : val(v) {}
};
Node* remove(Node* node, int key) {
    if (!node) return nullptr;
    if (key < node->val) node->left = remove(node->left, key);
    else if (key > node->val) node->right = remove(node->right, key);
    else if (!node->left || !node->right) {
        Node* child = node->left ? node->left : node->right;
        delete node;
        return child;
    } else {
        Node* successor = node->right;
        while (successor->left) successor = successor->left;
        node->val = successor->val;
        node->right = remove(node->right, successor->val);
    }
    return node;
}
void print(Node* node) {
    if (!node) return;
    print(node->left); std::cout << node->val << ' '; print(node->right);
}
void clear(Node* node) {
    if (!node) return;
    clear(node->left); clear(node->right); delete node;
}
int main() {
    Node* root = new Node(10);
    root->left = new Node(5); root->right = new Node(15);
    root->right->left = new Node(12);
    root = remove(root, 10); root = remove(root, 99);
    print(root); clear(root);
}
```

```java
class DeleteExample {
    static class Node {
        int val; Node left, right;
        Node(int val) { this.val = val; }
    }
    static Node remove(Node node, int key) {
        if (node == null) return null;
        if (key < node.val) node.left = remove(node.left, key);
        else if (key > node.val) node.right = remove(node.right, key);
        else if (node.left == null) return node.right;
        else if (node.right == null) return node.left;
        else {
            Node successor = node.right;
            while (successor.left != null) successor = successor.left;
            node.val = successor.val;
            node.right = remove(node.right, successor.val);
        }
        return node;
    }
    static void print(Node node) {
        if (node == null) return;
        print(node.left); System.out.print(node.val + " "); print(node.right);
    }
    public static void main(String[] args) {
        Node root = new Node(10);
        root.left = new Node(5); root.right = new Node(15);
        root.right.left = new Node(12);
        root = remove(root, 10); root = remove(root, 99);
        print(root);
    }
}
```

```python
class Node:
    def __init__(self, val):
        self.val = val
        self.left = self.right = None

def remove(node, key):
    if node is None:
        return None
    if key < node.val:
        node.left = remove(node.left, key)
    elif key > node.val:
        node.right = remove(node.right, key)
    elif node.left is None:
        return node.right
    elif node.right is None:
        return node.left
    else:
        successor = node.right
        while successor.left is not None:
            successor = successor.left
        node.val = successor.val
        node.right = remove(node.right, successor.val)
    return node

def inorder(node):
    return inorder(node.left) + [node.val] + inorder(node.right) if node else []

root = Node(10)
root.left, root.right = Node(5), Node(15)
root.right.left = Node(12)
root = remove(root, 10)
root = remove(root, 99)
print(inorder(root))
```

For the shown tree, deleting root `10` uses successor `12`; deleting absent `99` changes nothing. The C++ and Java programs print `5 12 15`; Python prints `[5, 12, 15]`. Deleting `5` afterward removes a leaf. In a separate tree with root `15` and only left child `12`, deleting `15` returns `12` as the new root. The recursive deletion uses O(h + 1) time and call-stack space. C++ explicitly frees removed nodes and clears the remaining tree; Java and Python reclaim unreachable nodes automatically.

## Remember

- BST operations take **O(log N) worst-case time** when the tree maintains logarithmic height.
- In a **skewed** BST (for example, distinct sorted keys inserted into an initially empty BST without rebalancing), height can be O(N), degrading worst-case operations to O(N) linear time.
- Deletion has three cases: leaf, single child, and two children (using an in-order successor or predecessor).

**Practical application:** An ordered event index can search or insert by timestamp; a self-balancing BST avoids the linear-height chain caused by already sorted insertions.

**Example input and result:** For root 10 with children 5 and 15, searching for 5 prints `Found: 5`.

## Summary

Binary Search Trees provide hierarchical search and modification in O(h + 1) time for height h. Tree balance is critical: skewed trees lose their logarithmic efficiency and perform like linked lists.
