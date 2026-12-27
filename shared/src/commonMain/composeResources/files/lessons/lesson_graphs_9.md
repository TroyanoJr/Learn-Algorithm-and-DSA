# Minimum Spanning Trees: Prim's Algorithm

A **spanning tree** connects every vertex of a connected undirected graph without cycles. A **minimum spanning tree** (MST) has the smallest possible sum of edge weights among spanning trees. Prim's algorithm grows a tree from a starting vertex. At each step it chooses the least-weight edge crossing the cut between visited and unvisited vertices, then visits its other endpoint. This greedy choice is safe for an MST; tie choices can produce different MSTs of equal total cost.

## Guided Example

For A–B = 2, A–D = 3, B–C = 1, C–D = 4 and A–C = 5, starting at A chooses A–B, B–C and A–D for total cost 6. The third choice is A–D because it is lighter than C–D. Edges between two visited vertices cannot cross the cut, so they cannot create a cycle in the selected tree. This minimizes the **total tree weight**, not the distance from A to every vertex; shortest-path algorithms solve a different problem.

If no cut edge exists before all vertices are visited, the graph is disconnected. The chosen edges span only the start vertex's component, so report that no spanning tree exists for the whole graph. A single vertex needs zero edges and has total 0. Kruskal's algorithm is another MST method: it considers edges globally in weight order and avoids cycles.

## Complexity

The visualizer scans and sorts up to m candidate edges at each of at most n visited vertices. Its time is O(n(m + 1) log(m + 2)) using expected constant-time set membership. One step needs O(n + m) working space. The recorded trace also stores snapshots of the visited vertices, candidates and selected edges, so retaining all steps can use O(n(n + m)) space. It accepts negative weights. It resolves equal weights by canonical endpoint names; duplicate parallel edges with identical endpoints and weight are equivalent.

## Code Example: Prim

For clarity, these implementations scan for the minimum directly; the same endpoint ordering resolves ties. Java and Python use hash sets with expected constant-time membership, giving O(n(m + 1)) expected time. The C++ example uses an ordered set, giving O(n(m + 1) log(n + 1)) time. C++ and Java use O(n) auxiliary space; Python also builds a candidate list, using O(n + m) auxiliary space. These bounds exclude the input graph and output.

```pseudocode
visited = {start}; selected = []; total = 0
while true:
    candidates = edges with exactly one endpoint in visited
    sort candidates by (weight, smaller endpoint, larger endpoint)
    if candidates is empty: break
    edge = first candidate
    append edge to selected; add edge.weight to total
    add both endpoints to visited
if size(visited) != number of vertices: report disconnected
else: report selected and total
// Input: A-B=2, A-D=3, B-C=1, C-D=4, A-C=5; start A.
// Result: A-B, B-C, A-D; total weight 6.
```

```cpp
#include <algorithm>
#include <iostream>
#include <set>
#include <tuple>
#include <vector>
struct Edge { char a, b; int w; };
auto key(const Edge& e) { return std::make_tuple(e.w, std::min(e.a,e.b), std::max(e.a,e.b)); }
int main() {
    std::vector<Edge> edges{{'A','B',2},{'A','D',3},{'B','C',1},{'C','D',4},{'A','C',5}};
    std::set<char> vertices{'A','B','C','D'}, visited{'A'};
    long long total = 0;
    while (true) {
        const Edge* best = nullptr;
        for (const auto& e : edges) if (visited.count(e.a) != visited.count(e.b))
            if (!best || key(e) < key(*best)) best = &e;
        if (!best) break;
        std::cout << best->a << '-' << best->b << ' ';
        total += best->w; visited.insert(best->a); visited.insert(best->b);
    }
    if (visited.size() != vertices.size()) std::cout << "disconnected";
    else std::cout << "total=" << total;
}
// Input: A-B=2, A-D=3, B-C=1, C-D=4, A-C=5; start A.
// Result: A-B, B-C, A-D; total weight 6.
```

```java
import java.util.*;
class PrimExample {
    static class Edge { String a, b; int w; Edge(String a, String b, int w) { this.a=a; this.b=b; this.w=w; } }
    static int compare(Edge x, Edge y) {
        int c = Integer.compare(x.w, y.w);
        if (c != 0) return c;
        c = min(x.a,x.b).compareTo(min(y.a,y.b));
        return c != 0 ? c : max(x.a,x.b).compareTo(max(y.a,y.b));
    }
    static String min(String a, String b) { return a.compareTo(b) < 0 ? a : b; }
    static String max(String a, String b) { return a.compareTo(b) > 0 ? a : b; }
    public static void main(String[] args) {
        List<Edge> edges = Arrays.asList(new Edge("A","B",2), new Edge("A","D",3), new Edge("B","C",1), new Edge("C","D",4), new Edge("A","C",5));
        Set<String> vertices = new HashSet<>(Arrays.asList("A","B","C","D"));
        Set<String> visited = new HashSet<>(Arrays.asList("A")); long total = 0;
        while (true) {
            Edge best = null;
            for (Edge e : edges) if (visited.contains(e.a) != visited.contains(e.b))
                if (best == null || compare(e, best) < 0) best = e;
            if (best == null) break;
            System.out.print(best.a + "-" + best.b + " ");
            total += best.w; visited.add(best.a); visited.add(best.b);
        }
        System.out.println(visited.size() == vertices.size() ? "total=" + total : "disconnected");
    }
}
// Input: A-B=2, A-D=3, B-C=1, C-D=4, A-C=5; start A.
// Result: A-B, B-C, A-D; total weight 6.
```

```python
def prim(vertices, edges, start):
    visited, selected, total = {start}, [], 0
    while True:
        candidates = [e for e in edges if (e[0] in visited) != (e[1] in visited)]
        if not candidates: break
        edge = min(candidates, key=lambda e: (e[2], min(e[0], e[1]), max(e[0], e[1])))
        selected.append(edge)
        visited.update(edge[:2]); total += edge[2]
    return selected, total, len(visited) == len(vertices)

edges = [('A','B',2), ('A','D',3), ('B','C',1), ('C','D',4), ('A','C',5)]
selected, total, connected = prim({'A','B','C','D'}, edges, 'A')
print([(a, b) for a, b, w in selected], total, connected)
# Input: A-B=2, A-D=3, B-C=1, C-D=4, A-C=5; start A.
# Result: A-B, B-C, A-D; total weight 6.
```

C++ and Java print `A-B B-C A-D total=6`. Python prints `[('A', 'B'), ('B', 'C'), ('A', 'D')] 6 True`.

**Practical application:** Connect four buildings with cables. Each possible cable has a length; Prim chooses links that connect every building while minimizing the total cable length.
