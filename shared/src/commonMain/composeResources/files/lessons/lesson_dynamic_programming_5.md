# 0/1 Knapsack Problem

The **0/1 Knapsack Problem** is a classic optimization problem: given a set of items, each with a weight and a value, determine which items to include in a collection so that the total weight is less than or equal to a given capacity `W` and the total value is maximized. Each item can be taken whole or left behind (0/1 choice).

## State Definition and Recurrence

- **State Definition**: Let `dp[i][w]` represent the maximum value achievable using a subset of the first `i` items with a maximum weight capacity `w`.
- **Choices for Item `i`**:
  1. **Exclude Item `i`**: Value remains `dp[i - 1][w]`.
  2. **Include Item `i`** (if `weight[i] <= w`): Value becomes `value[i] + dp[i - 1][w - weight[i]]`.
- **Recurrence Relation**:
  If the item fits, `dp[i][w] = max(dp[i-1][w], value[i] + dp[i-1][w - weight[i]])`; otherwise `dp[i][w] = dp[i-1][w]`. Here item i is numbered from 1; the examples use zero-based arrays, so item i corresponds to index i-1. The base `dp[0][w] = 0` permits selecting no items.

## Space Optimization (`O(N * W) -> O(W)`)

Since row `i` only depends on row `i-1`, we can optimize 2D space down to a single 1D array of size `O(W)` by iterating weights **backwards** from `W` down to `weight[i]`.

### Code Example: 0/1 Knapsack Problem

The following code calculates the maximum knapsack value for weights `[2, 3]` and values `[3, 4]` with capacity `5`; the result is 7. Assume matching array lengths, non-negative integer capacity, positive integer weights and values whose sums fit the numeric type. These examples do not validate inputs. Descending capacities prevent reusing the current item. The one-dimensional table gives the optimal value, not the selected items; reconstruction needs additional information.

```pseudocode
// Visit capacities in descending order so each item is used at most once.
function knapsack(weights, values, capacity)
    dp = array of size (capacity + 1) filled with 0
    
    for i from 0 to length(weights) - 1 do
        w = weights[i]
        v = values[i]
        for c from capacity down to w do
            dp[c] = max(dp[c], v + dp[c - w])
        end for
    end for
    return dp[capacity]
end function

print(knapsack([2, 3], [3, 4], 5))

// Input: weights [2, 3], values [3, 4], capacity 5.
// Result: maximum value 7.
```
```cpp
// Visit capacities in descending order so each item is used at most once.
#include <iostream>
#include <vector>
#include <algorithm>

int knapsack(const std::vector<int>& weights, const std::vector<int>& values, int capacity) {
    std::vector<int> dp(capacity + 1, 0);
    
    for (size_t i = 0; i < weights.size(); ++i) {
        int w = weights[i];
        int v = values[i];
        for (int c = capacity; c >= w; --c) {
            dp[c] = std::max(dp[c], v + dp[c - w]);
        }
    }
    return dp[capacity];
}

int main() {
    std::vector<int> weights = {2, 3};
    std::vector<int> values = {3, 4};
    std::cout << knapsack(weights, values, 5) << '\n';
}

// Input: weights [2, 3], values [3, 4], capacity 5.
// Result: maximum value 7.
```
```java
// Visit capacities in descending order so each item is used at most once.
class KnapsackExample {
    static int knapsack(int[] weights, int[] values, int capacity) {
        int[] dp = new int[capacity + 1];
        
        for (int i = 0; i < weights.length; i++) {
            int w = weights[i];
            int v = values[i];
            for (int c = capacity; c >= w; c--) {
                dp[c] = Math.max(dp[c], v + dp[c - w]);
            }
        }
        return dp[capacity];
    }

    public static void main(String[] args) {
        int[] weights = {2, 3};
        int[] values = {3, 4};
        System.out.println(knapsack(weights, values, 5));
    }
}

// Input: weights [2, 3], values [3, 4], capacity 5.
// Result: maximum value 7.
```
```python
# Visit capacities in descending order so each item is used at most once.
def knapsack(weights, values, capacity):
    dp = [0] * (capacity + 1)
    for w_i, v_i in zip(weights, values):
        for c in range(capacity, w_i - 1, -1):
            dp[c] = max(dp[c], v_i + dp[c - w_i])
    return dp[capacity]

print(knapsack([2, 3], [3, 4], 5))

# Input: weights [2, 3], values [3, 4], capacity 5.
# Result: maximum value 7.
```

## Complexity Analysis

- **Time Complexity**: `O(W + N * (W + 1))`, including initialization and item iteration; usually written `O(N * W)` for positive N and W. This is pseudopolynomial in the numerical capacity, not necessarily polynomial in its encoded bit length.
- **Space Complexity**: `O(W + 1)` auxiliary space using a 1D backward-iterating table.

**Practical application:** A small business has a fixed budget and several indivisible purchases, each with a cost and a benefit. Choose the combination with the highest total benefit without exceeding the budget. A capacity-indexed table is useful when the integer budget is small enough.

## Summary

The 0/1 Knapsack problem evaluates whether to include or exclude items. Iterating capacity backwards in a 1D array optimizes space to `O(W)`.
