# 0/1 Knapsack with Branch and Bound

The **0/1 Knapsack Problem** is a classic optimization task: given items with weights and values and a maximum capacity `W`, choose a subset of items to maximize total value without exceeding capacity. Branch and Bound solves this efficiently using fractional knapsack relaxations as optimistic upper bounds.

**Connection to earlier lessons:** Review Fractional Knapsack (Greedy) for ratio-based fractional selection and 0/1 Knapsack Problem (Dynamic Programming) for the indivisible-item objective. Branch and Bound uses fractions only to bound possible integer solutions; it never treats a fractional selection as a feasible 0/1 answer.

## Fractional Relaxation as an Upper Bound

To estimate the maximum possible value achievable down any subtree in a maximization problem:
- **Fractional Relaxation**: Allow items to be divided into fractions. This can be solved greedily in `O(N log N)` time by sorting items by value-to-weight ratio.
- **Optimistic Bound**: The fractional knapsack value serves as an upper bound for the 0/1 integer knapsack problem. For integer-valued values, prune when its exact integer floor is less than or equal to the feasible incumbent; do not compare a rounded display value to the incumbent.
- **Preconditions and arithmetic**: Every item weight must be positive, values must be non-negative, capacity must be non-negative, and the current partial selection must be feasible. The remaining items must be sorted by nonincreasing value-to-weight ratio. The fractional calculation must use real-number division. For example, with 3 units of capacity and an item of weight 5 and value 18, the relaxation contributes `18 * (3.0 / 5.0) = 10.8`, not integer-divided `10`.

### Code Example: 0/1 Knapsack Branch and Bound Upper Bound

The following code calculates the fractional knapsack upper bound for remaining items given current weight and value. It assumes the stated preconditions and does not validate them. When current weight exceeds capacity, handle that node as infeasible instead of using this formula. The examples use floating-point arithmetic for illustration: rounding can underestimate the mathematical bound, so production pruning must use an exact rational bound or a conservatively rounded upper bound, not a potentially underestimated double.

```pseudocode
function fractionalUpperBound(capacity, currentWeight, currentValue, sortedItems, currentIndex)
    upperBound = currentValue
    remainingCapacity = capacity - currentWeight
    
    for i from currentIndex to length(sortedItems) - 1 do
        if sortedItems[i].weight <= remainingCapacity then
            remainingCapacity = remainingCapacity - sortedItems[i].weight
            upperBound = upperBound + sortedItems[i].value
        else
            upperBound = upperBound + sortedItems[i].value * (remainingCapacity / sortedItems[i].weight)
            break
        end if
    end for
    return upperBound
end function

print("Knapsack upper bound calculation ready")
```
```cpp
#include <iostream>
#include <vector>
#include <algorithm>

struct Item {
    double weight;
    double value;
};

double computeUpperBound(double capacity, double currentWeight, double currentValue, 
                         const std::vector<Item>& items, size_t startIndex) {
    double upperBound = currentValue;
    double remainingCapacity = capacity - currentWeight;

    for (size_t i = startIndex; i < items.size(); ++i) {
        if (items[i].weight <= remainingCapacity) {
            remainingCapacity -= items[i].weight;
            upperBound += items[i].value;
        } else {
            upperBound += items[i].value * (remainingCapacity / items[i].weight);
            break;
        }
    }
    return upperBound;
}

int main() {
    std::vector<Item> items = {{2.0, 40.0}, {3.0, 50.0}, {5.0, 100.0}};
    std::stable_sort(items.begin(), items.end(), [](const Item& a, const Item& b) { return a.value / a.weight > b.value / b.weight; });
    std::cout << "Upper bound: " << computeUpperBound(10.0, 0.0, 0.0, items, 0) << '\n';
}
```
```java
class KnapsackBranchBound {
    static class Item {
        double weight, value;
        Item(double w, double v) { this.weight = w; this.value = v; }
    }

    static double computeUpperBound(double capacity, double currentWeight, double currentValue,
                                    Item[] items, int startIndex) {
        double upperBound = currentValue;
        double remainingCapacity = capacity - currentWeight;

        for (int i = startIndex; i < items.length; i++) {
            if (items[i].weight <= remainingCapacity) {
                remainingCapacity -= items[i].weight;
                upperBound += items[i].value;
            } else {
                upperBound += items[i].value * (remainingCapacity / items[i].weight);
                break;
            }
        }
        return upperBound;
    }

    public static void main(String[] args) {
        Item[] items = {new Item(2.0, 40.0), new Item(3.0, 50.0), new Item(5.0, 100.0)};
        java.util.Arrays.sort(items, (a, b) -> Double.compare(b.value / b.weight, a.value / a.weight));
        System.out.println("Upper bound: " + computeUpperBound(10.0, 0.0, 0.0, items, 0));
    }
}
```
```python
def compute_upper_bound(capacity, current_weight, current_value, items, start_index):
    upper_bound = current_value
    remaining_capacity = capacity - current_weight

    for i in range(start_index, len(items)):
        if items[i]["weight"] <= remaining_capacity:
            remaining_capacity -= items[i]["weight"]
            upper_bound += items[i]["value"]
        else:
            upper_bound += items[i]["value"] * (remaining_capacity / items[i]["weight"])
            break
    return upper_bound

items = [{"weight": 2.0, "value": 40.0}, {"weight": 3.0, "value": 50.0}, {"weight": 5.0, "value": 100.0}]
items.sort(key=lambda item: item["value"] / item["weight"], reverse=True)
print("Upper bound:", compute_upper_bound(10.0, 0.0, 0.0, items, 0))
```

## Complexity Analysis

- **Initial sorting**: `O(N log N)` once; every fractional bound over the remaining sorted suffix is `O(N)`.
- **Worst case**: the search has `O(2ᴺ)` nodes and `O(N × 2ᴺ)` total time with linear bound calculations.
- **Memory**: DFS recursion depth is `O(N)`, while recorded snapshots, copied selections, or a best-first frontier can require substantially more (up to `O(2ᴺ)` frontier nodes).

## Summary

Solving 0/1 Knapsack with Branch and Bound uses fractional knapsack relaxations to establish optimistic upper bounds, effectively pruning subtrees that cannot surpass the incumbent value.
