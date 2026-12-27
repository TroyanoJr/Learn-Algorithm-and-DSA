# Bottom-Up Tabulation and Space Optimization

While Top-Down DP uses recursion with memoization, **Bottom-Up DP (Tabulation)** solves subproblems iteratively starting from the base cases and building up to the final target answer.

## Bottom-Up Tabulation vs. Top-Down Memoization

| Property | Top-Down (Memoization) | Bottom-Up (Tabulation) |
|---|---|---|
| **Approach** | Recursive (start at target, recurse down to base cases) | Iterative (start at base cases, compute up to target) |
| **Storage** | Hash map or array cache | Table array (`dp[]`) filled sequentially |
| **Call Stack** | Uses `O(N)` recursive call stack space | No call stack overhead |
| **Subproblem Evaluation** | Only computes required subproblems | Evaluates all table entries in order |

## Space Optimization (`O(N) -> O(1)`)

In many 1D DP problems, calculating state `dp[i]` only depends on a fixed number of immediately preceding states (such as `dp[i - 1]` and `dp[i - 2]`). In such cases, we can eliminate the full array and maintain only two variable values, reducing auxiliary space complexity from `O(N)` to `O(1)`.

### Code Example: Space-Optimized Bottom-Up DP (Climbing Stairs)

For non-negative N, count one way to climb zero stairs (do nothing), one way to climb one stair, and two ways to climb two stairs. For i >= 2, `dp[i] = dp[i-1] + dp[i-2]`. The following code computes this iteratively in `O(N)` time and `O(1)` space.

*Note on Integer Overflow*: For `N >= 46`, the number of ways to climb stairs exceeds 32-bit signed integer limits (`climbStairs(46) = 2,971,215,073`). The C++ and Java 64-bit signed examples fit through N = 91; N = 92 overflows. Python integers grow beyond fixed-width limits, so the O(N) time assumes constant-cost arithmetic.

```pseudocode
function climbStairs(n)
    if n == 0 then return 1 end if
    if n <= 2 then
        return n
    end if
    prev2 = 1 // Ways to climb 1 stair
    prev1 = 2 // Ways to climb 2 stairs
    
    for i from 3 to n do
        current = prev1 + prev2
        prev2 = prev1
        prev1 = current
    end for
    return prev1
end function

print(climbStairs(46))

// Input: 46 stairs, steps of 1 or 2.
// Result: 2971215073 ways.
```
```cpp
#include <iostream>

long long climbStairs(int n) {
    if (n == 0) return 1;
    if (n <= 2) {
        return n;
    }
    long long prev2 = 1; // Ways for 1 stair
    long long prev1 = 2; // Ways for 2 stairs
    
    for (int i = 3; i <= n; ++i) {
        long long current = prev1 + prev2;
        prev2 = prev1;
        prev1 = current;
    }
    return prev1;
}

int main() {
    std::cout << climbStairs(46) << '\n';
}

// Input: 46 stairs, steps of 1 or 2.
// Result: 2971215073 ways.
```
```java
class StairClimbingTabulation {
    static long climbStairs(int n) {
        if (n == 0) return 1;
        if (n <= 2) {
            return n;
        }
        long prev2 = 1; // Ways for 1 stair
        long prev1 = 2; // Ways for 2 stairs
        
        for (int i = 3; i <= n; i++) {
            long current = prev1 + prev2;
            prev2 = prev1;
            prev1 = current;
        }
        return prev1;
    }

    public static void main(String[] args) {
        System.out.println(climbStairs(46));
    }
}

// Input: 46 stairs, steps of 1 or 2.
// Result: 2971215073 ways.
```
```python
# Keep only the previous two values required by the next recurrence.
def climb_stairs(n):
    if n == 0:
        return 1
    if n <= 2:
        return n
    prev2 = 1
    prev1 = 2
    for _ in range(3, n + 1):
        current = prev1 + prev2
        prev2 = prev1
        prev1 = current
    return prev1

print(climb_stairs(46))

# Input: 46 stairs, steps of 1 or 2.
# Result: 2971215073 ways.
```

## Remember

- **Tabulation (Bottom-Up)** builds solutions iteratively from base cases up to target `N`.
- It avoids recursion and function call stack overhead.
- When state `dp[i]` depends only on a few prior values, space can be optimized to `O(1)`.

**Practical application:** A monitoring app calculates a score for each new sensor reading from the previous two scores. If its recurrence needs only those two scores, it can discard older ones instead of storing a growing history. The stairs example uses the same memory-saving pattern.

**Example input and result:** With 46 stairs and moves of one or two steps, the example returns `2971215073` ways.

## Summary

Bottom-Up Tabulation evaluates DP tables iteratively without recursive stack overhead. Using rolling variables optimizes 1D DP auxiliary space to `O(1)`.
