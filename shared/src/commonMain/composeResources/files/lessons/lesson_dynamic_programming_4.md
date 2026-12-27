# 2D Subproblem Grids: Unique Paths in a Grid

Many dynamic programming problems extend 1D arrays into 2D grid matrices where each state depends on adjacent cells (such as top and left neighbors).

## Defining 2D Grid DP States

- **State Definition**: Let `dp[r][c]` represent the total number of unique paths to reach cell `(r, c)` from top-left `(0, 0)`.
- **Transitions**: Since movement is restricted to Down `(r+1, c)` and Right `(r, c+1)`, a cell can only be reached from its top cell `(r-1, c)` or left cell `(r, c-1)`:
  `dp[r][c] = dp[r-1][c] + dp[r][c-1]`
- **Base Cases**: The first row `dp[0][c] = 1` and first column `dp[r][0] = 1` each have exactly 1 unique path (moving strictly right or strictly down).

## Space Optimization (`O(R * C) -> O(C)`)

Because computing row `r` only requires values from row `r` (left) and row `r-1` (top), we can optimize 2D grid space from `O(R * C)` down to a single 1D row buffer of size `O(C)`.

### Code Example: Grid Unique Paths

The following code calculates unique paths in an obstacle-free `R x C` grid. Assume rows and columns are positive integers: the code does not validate zero or negative dimensions. For one row or column there is exactly one path. Row-major updating uses the previous-row value at `dp[c]` and the current-row left neighbor at `dp[c-1]`.

*Note on Integer Overflow*: For larger grids (such as a `20 x 20` grid), the number of unique paths is `35,345,263,800`, which exceeds 32-bit signed integer limits. The C++ and Java examples use 64-bit signed integers, which fit 20 x 20 but can overflow for larger grids. Python integers grow dynamically; constant-cost arithmetic is an assumption of the stated time bound.

```pseudocode
// The current cell combines paths from above and from the updated left cell.
function uniquePaths(rows, cols)
    dp = array of size cols filled with 1
    
    for r from 1 to rows - 1 do
        for c from 1 to cols - 1 do
            dp[c] = dp[c] + dp[c - 1]
        end for
    end for
    return dp[cols - 1]
end function

print(uniquePaths(20, 20))

// Input: 20 x 20 grid, right/down only.
// Result: 35345263800 paths.
```
```cpp
// The current cell combines paths from above and from the updated left cell.
#include <iostream>
#include <vector>

long long uniquePaths(int rows, int cols) {
    std::vector<long long> dp(cols, 1);
    
    for (int r = 1; r < rows; ++r) {
        for (int c = 1; c < cols; ++c) {
            dp[c] += dp[c - 1];
        }
    }
    return dp[cols - 1];
}

int main() {
    std::cout << uniquePaths(20, 20) << '\n';
}

// Input: 20 x 20 grid, right/down only.
// Result: 35345263800 paths.
```
```java
// The current cell combines paths from above and from the updated left cell.
import java.util.Arrays;

class UniquePathsExample {
    static long uniquePaths(int rows, int cols) {
        long[] dp = new long[cols];
        Arrays.fill(dp, 1L);
        
        for (int r = 1; r < rows; r++) {
            for (int c = 1; c < cols; c++) {
                dp[c] += dp[c - 1];
            }
        }
        return dp[cols - 1];
    }

    public static void main(String[] args) {
        System.out.println(uniquePaths(20, 20));
    }
}

// Input: 20 x 20 grid, right/down only.
// Result: 35345263800 paths.
```
```python
# The current cell combines paths from above and from the updated left cell.
def unique_paths(rows, cols):
    dp = [1] * cols
    for r in range(1, rows):
        for c in range(1, cols):
            dp[c] += dp[c - 1]
    return dp[cols - 1]

print(unique_paths(20, 20))

# Input: 20 x 20 grid, right/down only.
# Result: 35345263800 paths.
```

## Complexity Analysis

- **Time Complexity**: `O(R * C)`, visiting every cell once.
- **Space Complexity**: Optimized to `O(C)` auxiliary space using a 1D running row.

**Practical application:** A warehouse robot is restricted to moves right or down on a grid. Count how many routes reach each cell using the counts above and to its left. This model assumes no obstacles; blocked cells would contribute zero routes.

**Example input and result:** For a 20 × 20 unobstructed grid, the right/down path count is `35345263800`.

## Summary

2D grid DP problems sum transition paths from top and left neighbors. Using a 1D rolling array optimizes memory from `O(R * C)` to `O(C)`.
