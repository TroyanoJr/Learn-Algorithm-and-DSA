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

## Remember

- BST operations take **O(log N) worst-case time** when the tree maintains logarithmic height.
- In a **skewed** BST (for example, distinct sorted keys inserted into an initially empty BST without rebalancing), height can be O(N), degrading worst-case operations to O(N) linear time.
- Deletion has three cases: leaf, single child, and two children (using an in-order successor or predecessor).

**Practical application:** An ordered event index can search or insert by timestamp; a self-balancing BST avoids the linear-height chain caused by already sorted insertions.

**Example input and result:** For root 10 with children 5 and 15, searching for 5 prints `Found: 5`.

## Summary

Binary Search Trees provide hierarchical search and modification in O(h + 1) time for height h. Tree balance is critical: skewed trees lose their logarithmic efficiency and perform like linked lists.
