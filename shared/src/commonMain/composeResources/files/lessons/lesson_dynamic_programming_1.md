# Dynamic Programming Fundamentals and Memoization

**Dynamic Programming (DP)** is a powerful algorithmic technique used to solve complex problems by breaking them down into simpler, overlapping subproblems, solving each subproblem once, and storing their solutions to avoid redundant computations.

**Before you continue:** Recursion Fundamentals explains calls and base cases. Divide & Conquer Fundamentals explains decomposing a problem into smaller instances. Here the important new idea is reusing results when the same state recurs, rather than solving it again.

## When to Use Dynamic Programming

For optimization problems, two useful properties are:

1. **Optimal Substructure**: An optimal solution to the overall problem can be constructed from optimal solutions to its subproblems.
2. **Overlapping Subproblems**: The recursive solution solves the exact same subproblems repeatedly rather than generating unique subproblems at every step.

## Top-Down DP (Memoization)

**Memoization** (Top-Down) retains a recursive problem-solving approach while using a lookup table (such as an array or hash map) to cache previously computed subproblem results:
- **Before computing**: Check if the result for the current subproblem state is already in the lookup table (cache). An array lookup is `O(1)` for a valid index; hash-map lookup is expected `O(1)` under suitable hashing assumptions.
- **After computing**: Store the computed result in the lookup table before returning it.

### Code Example: Fibonacci with Top-Down Memoization

The standard recursive Fibonacci calculation takes exponential `O(2ⁿ)` time because it recomputes `Fib(N-2)` repeatedly. Memoization stores computed values, reducing time complexity to linear `O(N)` under constant-cost arithmetic, with O(N) cache and call-stack space.

*Note on Integer Overflow*: Standard 32-bit signed integers overflow for `N >= 47` (`Fib(47) = 2,971,215,073`). The C++ and Java examples use 64-bit signed integers, which hold Fibonacci values only through `N = 92`; `N = 93` overflows. Assume non-negative integer N and sufficient recursion depth. Python integers are arbitrary precision, so arithmetic is not constant-cost as N grows.

```pseudocode
function fibMemo(n, memo)
    if n <= 1 then
        return n
    end if
    if memo[n] != -1 then
        return memo[n] // Return cached result
    end if
    memo[n] = fibMemo(n - 1, memo) + fibMemo(n - 2, memo)
    return memo[n]
end function

// n = 47
memo = array of size 48 filled with -1
print(fibMemo(47, memo))

// Input: n = 47; F(0) = 0, F(1) = 1.
// Result: 2971215073.
```
```cpp
#include <iostream>
#include <vector>

long long fibMemo(int n, std::vector<long long>& memo) {
    if (n <= 1) {
        return n;
    }
    if (memo[n] != -1) {
        return memo[n]; // Return cached result
    }
    memo[n] = fibMemo(n - 1, memo) + fibMemo(n - 2, memo);
    return memo[n];
}

int main() {
    int n = 47;
    std::vector<long long> memo(n + 1, -1);
    std::cout << fibMemo(n, memo) << '\n';
}

// Input: n = 47; F(0) = 0, F(1) = 1.
// Result: 2971215073.
```
```java
import java.util.Arrays;

class FibonacciMemoization {
    static long fibMemo(int n, long[] memo) {
        if (n <= 1) {
            return n;
        }
        if (memo[n] != -1) {
            return memo[n]; // Return cached result
        }
        memo[n] = fibMemo(n - 1, memo) + fibMemo(n - 2, memo);
        return memo[n];
    }

    public static void main(String[] args) {
        int n = 47;
        long[] memo = new long[n + 1];
        Arrays.fill(memo, -1L);
        System.out.println(fibMemo(n, memo));
    }
}

// Input: n = 47; F(0) = 0, F(1) = 1.
// Result: 2971215073.
```
```python
def fib_memo(n, memo=None):
    if memo is None:
        memo = [-1] * (n + 1)
    if n <= 1:
        return n
    if memo[n] != -1:
        return memo[n]  # Return cached result
    memo[n] = fib_memo(n - 1, memo) + fib_memo(n - 2, memo)
    return memo[n]

print(fib_memo(47))

# Input: n = 47; F(0) = 0, F(1) = 1.
# Result: 2971215073.
```

## Remember

- DP is useful when subproblem results can be reused and the state captures needed information. Optimization problems commonly use optimal substructure; counting problems such as Fibonacci are not themselves optimization problems.
- **Memoization (Top-Down)** caches recursive function calls to eliminate redundant operations.
- Memoizing Fibonacci reduces execution time from exponential `O(2ⁿ)` to linear `O(N)`.

**Practical application:** A route planner on an acyclic network can cache the best cost from an already solved junction to the destination. If several routes reach that same junction, reuse the answer instead of calculating it again. The cache key must include any constraints that affect the remaining route.

**Example input and result:** The example computes F(47) with F(0) = 0 and F(1) = 1, returning `2971215073`.

## Summary

Dynamic Programming solves overlapping subproblems once. Memoization stores recursive results in a lookup table, transforming exponential recursion into `O(N)` execution.
