# Multidimensional Arrays

A multidimensional array uses two or more indices to identify an element. A two-dimensional array can be viewed as a grid of rows and columns, like the pixels in an image or the entries of a matrix.

## Key Concepts

- **Dimensions**: A rectangular matrix with `R` rows and `C` columns has `R × C` elements.
- **Zero-Based Indexing**: Rows run from `0` to `R - 1`; columns run from `0` to `C - 1`.
- **Access and Update**: `matrix[row][column]` identifies one element. Reading it or replacing it takes `O(1)` when each indexed access is constant time and the indices are valid.

## Step-by-Step Example

Consider this `2 × 3` matrix:

| Row | Col. 0 | Col. 1 | Col. 2 |
| --- | --- | --- | --- |
| 0 | 10 | 20 | 30 |
| 1 | 40 | 50 | 60 |

`matrix[1][2]` is `60`. Assigning `matrix[1][2] = 65` changes that element without changing its neighbors. A row-wise traversal visits `10, 20, 30, 40, 50, 60`; a column-wise traversal visits `10, 40, 20, 50, 30, 60`.

## Memory Layout

For a contiguous rectangular matrix, a linear offset counts elements from the beginning of its storage. With zero-based `row` and `column`:

- **Row-major**: `offset = row × C + column`. The example is stored as `10, 20, 30, 40, 50, 60`.
- **Column-major**: `offset = column × R + row`. The example is stored as `10, 40, 20, 50, 30, 60`.
- **Address**: `base address + offset × element size`.

For `[1][2]`, the row-major offset is `1 × 3 + 2 = 5`, while the column-major offset is `2 × 2 + 1 = 5`. At `[0][1]`, the offsets are `1` and `2`, respectively. With base address 1000 and four-byte elements, the latter addresses are 1004 and 1008.

Traversal order is the order in which a program visits cells; it does not change their physical storage order. A C++ built-in rectangular array stores rows contiguously in row-major order. Java arrays of arrays contain references to separate row arrays, and Python nested lists contain references to separate lists; neither necessarily forms a single contiguous block of values. The address formulas above apply to a contiguous representation with the specified layout, not automatically to nested structures.

## Traversal and Complexity

Nested loops visit all `R × C` cells in `O(R × C)` time. The matrix requires `O(R × C)` storage; traversal uses `O(1)` auxiliary space if it processes each cell in place. Access and update are `O(1)` under the indexed-access assumptions above. Matrices, images, game boards, and maps are common applications.

### Code Example

The examples print the row-wise sequence and then change `60` to `65`.

```pseudocode
// Visit each row, then each column; the indices identify one matrix cell.
matrix = [[10, 20, 30], [40, 50, 60]]
for row from 0 to 1 do
    for column from 0 to 2 do
        print(matrix[row][column])
    end for
end for
matrix[1][2] = 65
```
```cpp
// Visit each row, then each column; the indices identify one matrix cell.
#include <iostream>
int main() {
    int matrix[2][3] = {{10, 20, 30}, {40, 50, 60}};
    for (int row = 0; row < 2; ++row)
        for (int column = 0; column < 3; ++column)
            std::cout << matrix[row][column] << " ";
    matrix[1][2] = 65;
}
```
```java
// Visit each row, then each column; the indices identify one matrix cell.
public class MatrixExample {
    public static void main(String[] args) {
        int[][] matrix = {{10, 20, 30}, {40, 50, 60}};
        for (int row = 0; row < 2; row++)
            for (int column = 0; column < 3; column++)
                System.out.print(matrix[row][column] + " ");
        matrix[1][2] = 65;
    }
}
```
```python
# Visit each row, then each column; the indices identify one matrix cell.
matrix = [[10, 20, 30], [40, 50, 60]]
for row in range(2):
    for column in range(3):
        print(matrix[row][column], end=" ")
matrix[1][2] = 65
```

Output: `10 20 30 40 50 60`

To traverse by columns instead, make the column loop outermost and the row loop innermost. The output becomes `10 40 20 50 30 60`; the program has not rearranged the stored matrix.

**Practical application:** A photo is a grid of pixels. In row-major storage, processing a whole row visits neighboring memory locations, which can improve cache locality. Column-major storage instead favors columns.

## Summary

Multidimensional arrays use one index per dimension. Nested loops traverse the cells, while a contiguous layout maps coordinates to a linear offset according to its storage order.
