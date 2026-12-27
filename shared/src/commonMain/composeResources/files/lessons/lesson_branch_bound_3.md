# Best-First Search and Priority Queues

While backtracking commonly explores state-space trees using Depth-First Search (DFS), **Branch and Bound** frequently employs **Best-First Search** backed by a **priority queue** (min-heap or max-heap).

**Connection to earlier lessons:** Priority Queues and Heap Sort introduces priority-based removal, and Heap Properties and Array Representation explains min-heaps. Review Bounds, Incumbents, and Pruning for the distinction between a bound and a feasible incumbent. A priority queue decides which live node is examined next; it does not by itself justify pruning.

## Best-First Node Selection

Instead of blindly following a rigid DFS or BFS order, Best-First Search first **selects** the live node with the most promising bound (e.g., the minimum lower bound for minimization tasks), then processes it and expands it only if it is not pruned:
- **Priority Queue**: Stores active nodes ordered by their bound values.
- **Immediate Promise**: By expanding the most promising node first, the algorithm often discovers high-quality feasible solutions early, lowering the incumbent cost and enabling more aggressive pruning of remaining branches.

## Search Strategy vs. Correctness

- **Strategy**: Queue ordering and node selection order affect search efficiency and speed in finding the optimal solution.
- **Correctness**: Correctness requires valid bounds, feasible incumbents, and correct selection, processing, expansion, and pruning logic. Bound tightness affects efficiency, not the mathematical validity of a correct search.

### Code Example: Priority Queue Node Selection

The following code demonstrates selecting the most promising node using a min-heap priority queue comparison.

```pseudocode
function selectNextNode(pq)
    if pq is empty then
        return null
    end if
    bestNode = pq.poll() // Extract node with minimum bound
    return bestNode
end function

pq = min-priority queue ordered by bound
pq.add(Node(id=1, bound=12))
pq.add(Node(id=2, bound=8))
next = selectNextNode(pq)
print(next.id, next.bound) // 2, 8

// Input: nodes 1 and 2, bounds 12 and 8.
// Result: select node 2, bound 8; node 1 remains.
```
```cpp
#include <iostream>
#include <queue>
#include <vector>
#include <functional>

struct StateNode {
    int id;
    int bound;
    bool operator>(const StateNode& other) const {
        return bound > other.bound; // Min-heap ordering
    }
};

int main() {
    std::priority_queue<StateNode, std::vector<StateNode>, std::greater<StateNode>> pq;
    pq.push({1, 12});
    pq.push({2, 8});
    
    StateNode nextNode = pq.top();
    pq.pop();
    std::cout << "Next node ID: " << nextNode.id << " with bound: " << nextNode.bound << '\n';
}

// Input: nodes 1 and 2, bounds 12 and 8.
// Result: select node 2, bound 8; node 1 remains.
```
```java
// Select the live node with the smallest bound; this is not yet a feasible solution.
import java.util.PriorityQueue;
import java.util.Comparator;

class BestFirstSearchExample {
    static class StateNode {
        int id, bound;
        StateNode(int id, int bound) { this.id = id; this.bound = bound; }
    }

    public static void main(String[] args) {
        PriorityQueue<StateNode> pq = new PriorityQueue<>(Comparator.comparingInt(n -> n.bound));
        pq.offer(new StateNode(1, 12));
        pq.offer(new StateNode(2, 8));
        
        StateNode nextNode = pq.poll();
        System.out.println("Next node ID: " + nextNode.id + " with bound: " + nextNode.bound);
    }
}

// Input: nodes 1 and 2, bounds 12 and 8.
// Result: select node 2, bound 8; node 1 remains.
```
```python
import heapq

pq = []
heapq.heappush(pq, (12, 1))  # (bound, node_id)
heapq.heappush(pq, (8, 2))

best_bound, best_node = heapq.heappop(pq)
print(f"Next node ID: {best_node} with bound: {best_bound}")

# Input: nodes 1 and 2, bounds 12 and 8.
# Result: select node 2, bound 8; node 1 remains.
```

## Remember

- **Best-First Search** uses a priority queue to select the most promising live node first and expands it only when appropriate.
- Discovering good feasible solutions early helps establish tighter incumbents.
- Queue order affects efficiency. Correctness requires valid bounds, feasible incumbents, and correct search and pruning logic.

**Input and output:** two live nodes have `(id, bound)` pairs `(1, 12)` and `(2, 8)`. Selection returns node 2 with bound 8; node 1 remains in the queue. No feasible optimum is asserted by this selection alone.

**Practical application:** A scheduling tool may explore a partial assignment with estimated minimum cost 40 dollars before one with a 65 dollars bound. A priority queue picks the smaller bound first; it does not prove that the first completed schedule is optimal.

## Summary

Priority queues enable Best-First Branch and Bound, prioritizing nodes with promising bounds; the resulting speed and memory use depend on the instance and frontier size.
