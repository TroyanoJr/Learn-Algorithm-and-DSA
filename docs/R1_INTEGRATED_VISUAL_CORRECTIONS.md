# R1 integrated visual corrections — source checkpoint

These are source-grounded schematics, not screenshots or measured device results. The owner-reported baseline remains 2,050 unit tests; all source and tests below remain uncompiled and unexecuted. R1 and the individual physical-device checklists remain open.

## `lesson_arrays_6` — Multidimensional Arrays

Before: in each of the six scenarios, `MultidimensionalArrayVisualizationCard` placed `Steps → weighted explanation/legend/count → Current Operation → weighted operation` in a full-height details column. The two weighted groups filled their allocated heights even when text was shorter, leaving a gap before the operation. The owner also observed unused space above the details; its exact location and dimensions have not been measured.

After: when the measured maxima of the scenario's explanation group and operation both fit, the first group reserves exactly its tallest measured height across the scenario; the operation group uses its natural height. The heading therefore has a stable position across playback for that fitting case, and surplus no longer creates a weighted gap. In the stacked adaptive layout, this lesson alone also opts to reclaim scene-pane height beyond the established fitted scene footprint: the preferred details height becomes the greater of the original preference and the available height minus that footprint. The allocator still requires the complete measured details sequence and fitted scene to fit; if those reports are invalid or unavailable, the original split remains. No matrix, value, legend, operation or explanation changes. If the two group maxima do not fit, the original weighted and scrollable details fallback remains. Text-only sequence measurements are cached by scenario content and width. `MultidimensionalArrayDetailsAllocationTest` covers the fit boundary, invalid input and fitted-footprint guard; `MultidimensionalArrayDetailsUiTest` exercises operation placement in the access route. Owner: inspect all six scenarios and longest/terminal steps in portrait and landscape, normal and enlarged font; verify complete glyph bounds, stable placement, no scroll, the scene-to-details gap and unchanged initial scene size. No device measurement or complete resolution is claimed.

### R1 recovery pilot — landscape structural correction

The owner rejected the earlier visual result. The owner reports 2,073 unit tests passed and all 38 selected device tests passed across the prior run and targeted retest; these results precede this change and do not establish visual acceptance.

Source-grounded schematic, not a rendering:

```text
BEFORE: [title / status / close                         ]
        [scenario selector                             ]
        [scene pane              | educational pane    ]
        [playback controls                              ]

AFTER, landscape only for lesson_arrays_6:
        [title / status / close                         ]
        [scenario selector       | Steps / explanation ]
        [scene viewport          | Current Operation   ]
        [playback controls                              ]
```

The shared modal's opt-in landscape-body slot moves the existing selector composition into the matrix scene pane; all other callers retain the default slot behavior, and portrait keeps the original header placement. `MatrixLandscapeBody` measures the real selector once, reserves its measured height and the existing header gap, and gives only the remaining height to the scene viewport. The educational pane receives the full central height. It uses the same text-derived matrix scene envelope as the renderer and searches cached text-only widths: retain the preferred split when the details fit and the largest height-limited scene fit is preserved; otherwise use available width for complete details before reducing the scene's achievable fit. There is no trial subcomposition, layout feedback loop or asynchronous measurement in this matrix row.

`matrixMeasureDetailsEnvelope` measures the Steps heading, maximum complete explanation/legend/count group, Current Operation heading, and maximum complete operation independently at the actual width. The local fitted branch reserves that envelope and has no vertical scroll modifiers; its operation heading remains sequence-stable. The portrait shared allocator opts into the same group contract instead of the maximum individual-frame total. Invalid, overflowing or insufficient measurements do not authorize a fitted allocation. The existing weighted, individually scrollable details remain a safe fallback when no complete matrix allocation is established; this is not acceptance of an infeasible configuration. Matrix trace, labels, values, canvas drawing, playback and viewport state are unchanged.

`MultidimensionalArrayDetailsAllocationTest` adds a case where the longest explanation and operation occur in different frames and checks parent/child totals and deficit handling. `MultidimensionalArrayDetailsUiTest` retains its existing Access test and adds an unexecuted production-modal landscape fixture covering all six scenarios and forward/reverse steps, selector/scene/details bounds, measured budgets, text completeness, direct no-scroll content and stable operation placement. Its synchronous diagnostic observer records scenario, both limiting step indices, actual body/selector/scene/details dimensions, natural scene size, required text heights at the selected and widest possible details widths, any height deficit, and the allocation reason. No actual infeasible device dimensions have yet been observed by this source-only change; such a case remains OPEN until its recorded measurements and owner-reviewed solution are available. Owner: run the directed fixture and integrated regression, and inspect all six scenarios in landscape and portrait, normal/enlarged font, including selector touch, playback, reverse, reset, speed, pan/zoom and scene size. Physical-device acceptance remains open.

### Owner validation and matrix typography refinement

The owner visually validated the structural landscape layout in all six scenarios and reported excessive vertical spacing in Steps and Current Operation as the remaining issue. This validation applies to the structural version before the typography change; physical-device acceptance and validation of this refinement are not claimed.

Source finding: the app wraps content in the default Material 3 `MaterialTheme`. Its installed Material 3 source provides `typography.bodyLarge` as `LocalTextStyle`; the default BodyLarge token has a 24 sp line height. Matrix `Text` previously overrode font size and sometimes weight but left line height unspecified, and the matching measurement styles merged those same overrides into `LocalTextStyle`. Thus the inherited 24 sp line height is a source-level cause of oversized line spacing, although the exact rendered contribution and the new result require owner validation.

Before: Steps 12 sp bold, explanation 13 sp, legend/counter 10 sp, Current Operation heading 10 sp bold, and operation 12 sp; all inherited their line height from the local style, normally 24 sp under the app's default theme. No explicit gap preceded Current Operation. After: the same sizes and weights use respective line heights of 15, 17, 13, 13 and 16 sp; a 4 dp spacer precedes Current Operation. Existing colors, text and scene layout are unchanged. `matrixDetailsTexts` supplies the exact styles used both by rendering and by parent/child measurement. The 4 dp is included once in the matrix sequence envelope, in the grouped parent report, and in the local fallback's fixed-height calculation. Sequence-wide operation position remains reserved.

`MultidimensionalArrayDetailsAllocationTest` updates the parent/child budget and checks the six styles against an inherited 24 sp base. `MultidimensionalArrayDetailsUiTest` keeps its previous checks, verifies the measured gap and repeats the production landscape fixture at 1.5 font scale, including complete text and clipping checks. These new test sources are uncompiled and unexecuted. If enlarged typography cannot fit, the fixture's allocation diagnostics identify the scenario and measured deficit; no font-size reduction or universal fit is assumed. Owner validation remains necessary for this refinement and for physical-device acceptance.

## `lesson_trees_1` — Tree Fundamentals and Terminology

Before: `TreeFundamentalsDetailsAndStepsContent` sent seven separate node rows to `R2EducationalDetails` after the concept and tree measurements. Each row held the node ID, depth, height, and root/leaf role. The family has owner-reported visibility issues, but this individual lesson was not separately identified by the owner.

After: the same ordered entries are joined with ` | ` in one wrapping text component, after the unchanged concept and tree measurements. The original tree scene and highlighting remain. This can use fewer lines at adequate width; no particular number of lines or fit is claimed. `TreeFundamentalsDetailsTest` checks all node entries and roles across the trace; `TreeFundamentalsDetailsUiTest` checks the summary, explanation and operation bounds in one 360 × 600 dp panel. Owner: check each concept, especially depth/height and leaves, at normal and enlarged font, verifying all seven entries, scene and operation simultaneously. The `R2EducationalDetails` fallback remains.

The other three tree lessons share the bounded `R2EducationalDetails` fallback; the family-level report does not identify which ones actually clip or scroll. Their scenes, animations and content were not changed:

- `lesson_trees_2` — Binary Trees and Binary Search Trees: the ordering rule, validity/violation and scenario-specific skewed tree details enter that fallback. Check valid, violation and skewed scenarios at their longest and terminal steps.
- `lesson_trees_3` — Tree Traversals and Their Applications: visited count, complete visited order and, for level order, the front-to-rear queue enter that fallback. Check all four traversals, especially level-order queue peaks and each terminal order.
- `lesson_trees_4` — Binary Search Tree Operations, Complexity, and Trade-offs: target, complexity, inspected node and optional successor enter that fallback. Check search, insertion and all three deletion scenarios, especially the successor step.

For each, inspect both orientations and enlarged font and report actual clipped or scrollable regions and available bounds. The conditional source path is not a claim that every scenario fails.

## `lesson_graphs_7` — Dijkstra's Algorithm

Before: `DijkstraDetailsAndStepsContent` rendered a 15 sp operation badge, then Steps, then a bordered table wrapper with 4 dp horizontal and 3 dp vertical inset, a 2 dp title-to-row gap, individually bordered distance/predecessor cells, and the priority queue. The owner reported the table clipped.

After: the operation badge and its candidate-width style are 13 sp. The table title and the same individual cells are direct children of a full-width Column; the 4 dp horizontal and 3 dp vertical outer insets and outer border are removed, while the 2 dp title gap and per-cell padding, colors, distance/predecessor association and change highlights remain. This recovers 6 dp of vertical wrapper padding at scale 1, plus 8 dp of horizontal inset, subject to text reflow. The priority queue's vertical padding is 2 dp instead of 4 dp on each side; its horizontal padding, contents and highlights are unchanged. The graph, trace and Steps are unchanged. `DijkstraStructuredUiTest` now also checks each predecessor is positioned under its corresponding vertex. The structured candidate height is not proof of child fit. Owner: inspect all steps, especially the largest queue and table, landscape/portrait and enlarged font, including graph, complexity, all cells and controls; check responsiveness.

Continuation: NORMAL queue tokens retain 4 dp horizontal padding and 4 dp gaps between FlowRow elements, including the title. COMPACT uses 3 dp padding and 3 dp gaps; VERY_COMPACT uses 2 dp for each. Token text, ordering, colors and insertion/highlight effects are unchanged. The minimum-width estimate is now calculated for each mode's actual token padding, while still reserving the unchanged table and header. `GraphQueueDensityUiTest` exercises queue token order and bounds at each reported mode minimum in an unexecuted natural-height fixture; the existing full-panel and owner checks remain necessary.

Further continuation — source schematic, not a rendering: the four vertical sections remain `header → Steps → distance/predecessor table → priority queue`. Their three outer gaps were always 4 dp at scale 1; they are now 4 dp in NORMAL, 3 dp in COMPACT and 2 dp in VERY_COMPACT. At scale 1 that removes 3 or 6 dp of fixed spacing in the respective denser modes before any reflow. Cell contents, associations, queue and typography are unchanged. `GraphQueueDensityUiTest` adds unexecuted table-to-queue gap assertions alongside its existing order and bounds checks. Owner checks above remain required; no final-modal fit or acceptance is claimed.

Table-cell continuation: NORMAL retains 1 dp outer and 2 dp inner horizontal padding per side. COMPACT uses 1 dp outer and 1 dp inner; VERY_COMPACT uses 0.5 dp outer and 1 dp inner. The same equal-width cells and their distance/predecessor pairs remain. The structured minimum width is computed separately for each mode from its actual cell padding and all frame texts, while still including the existing header and queue requirements; invalid or overflowing measurements are rejected. The unexecuted `GraphQueueDensityUiTest` now also checks each shown value and its matching predecessor inside its own cell at each reported minimum width. Owner: verify all table values and associations in every trace step and both orientations, including enlarged font and responsiveness. Narrower required width does not by itself prove final-modal fit.

## `lesson_graphs_8` — Topological Sorting

Before: `TopologicalSortDetailsAndStepsContent` rendered a 15 sp operation badge, Steps, queue/order cards, then an in-degree table inside a bordered wrapper with 4 dp horizontal and 3 dp vertical insets and a 2 dp title-to-row gap. The owner reported clipped in-degrees.

After: the operation badge and its candidate-width style are 13 sp. The existing title and individually bordered/highlighted in-degree cells are direct children of a full-width Column; the outer wrapper and its insets are removed, saving 6 dp vertically and 8 dp horizontally at scale 1 before any text reflow. Queue and order cards retain 4 dp horizontal padding but use 2 dp rather than 4 dp vertical padding per side. The 2 dp title gap, queue/order arrangement, values and Kahn trace are unchanged. Existing `TopologicalStructuredUiTest` checks trace text and cell bounds; it is unexecuted. Owner: inspect every step, particularly steps 3/6 and 5/6 in the historical report, both orientations and enlarged font; verify all in-degrees, queue, order, graph, explanation and controls. Clipping is not declared solved.

Continuation: NORMAL queue/order tokens retain 4 dp horizontal padding and 3 dp gaps between FlowRow elements, including the titles. COMPACT uses 3 dp padding and 3 dp gaps; VERY_COMPACT uses 2 dp for each. Labels, queue order, output order, colors and effects are unchanged. Both the stable sequence-wide threshold for side-by-side queue/order cards and the overall queue minimum now use the corresponding mode's token padding, while still reserving the unchanged in-degree table. `GraphQueueDensityUiTest` exercises queue and output token order and bounds at each reported mode minimum in an unexecuted natural-height fixture. Full-modal fit, selection and animation still require the owner checks above.

Further continuation — source schematic, not a rendering: the four vertical sections remain `header → Steps → queue/order → in-degrees`. Their three outer gaps were always 3 dp at scale 1; they are now 3 dp in NORMAL, 2 dp in COMPACT and 1 dp in VERY_COMPACT. At scale 1 this removes 3 or 6 dp of fixed spacing in the denser modes before reflow. Queue/order placement, in-degree values and typography are unchanged. `GraphQueueDensityUiTest` adds unexecuted queue/order-to-table gap assertions alongside its existing order and bounds checks. Owner checks above remain required; no final-modal fit or acceptance is claimed.

Table-cell continuation: NORMAL retains 1 dp outer and 2 dp inner horizontal padding per side. COMPACT uses 1 dp outer and 1 dp inner; VERY_COMPACT uses 0.5 dp outer and 1 dp inner. Equal-width cells and their in-degree labels remain. The structured minimum width now uses each mode's actual insets and all frame values, alongside the existing header and queue requirements, and rejects invalid or overflowing measurements. `GraphQueueDensityUiTest` adds unexecuted per-cell value and bounds assertions at each reported mode minimum. Owner: verify every in-degree, queue, order and explanation together in every step, in both orientations and with enlarged fonts. No final-modal fit is claimed.

## R1-FIX — Fractional Knapsack AUTO_FIT rounding boundary

The owner ran the integrated regression: Debug and Release compilation, Debug APK assembly and Git diff checks succeeded; Shared had 1 failure in 1,795 tests, `FractionalKnapsackSceneTest.compactViewportKeepsAllMeasuredFieldsAndImprovesInitialFit` at `assertEquals(0f, state.translationY)`. These are owner results before this fix, not a fully validated replacement for the 2,050-test baseline.

Source-grounded calculation, not a rendered comparison: for the test's 240 × 224 viewport and 240 × 392 compact scene, AUTO_FIT chooses `224f / 392f = 0.5714286f`. The rounded Float product is `392f * scale = 224.00002f`. Previously, `initialY` and `applyClampedTranslation` both treated that product as genuine overflow: `initialY` became zero and `maxTy = (224.00002f - 392f) / 2f`, approximately `-83.99999f`; clamping requested zero yielded the reported translation. The earlier 396-high scene's product rounds below 224, so it did not enter that branch.

After: placement and translation clamping regard a dimension as overflowing only when its Float product exceeds the viewport **and** its scale exceeds the same rounded viewport/content quotient used by AUTO_FIT. Thus the reported fit keeps the same scale and receives zero translation; the next representable scale above the quotient remains eligible for genuine overflow handling when its product exceeds the viewport. For the near-fit case, CENTER and TOP use non-negative remaining height. There is no new tolerance, scene padding, sizing, gesture or ordinary overflow-clamp change. The shared boundary also applies to the horizontal axis and other `VisualizerCanvasState` consumers; actual overflow, centering and gesture behavior continue through their existing branches. The prior 4 dp item gaps, paired-header correction, existing scene padding, identities, fields and trace are untouched.

`FractionalKnapsackSceneTest` retains the failing assertion and adds explicit 240 × 392 dimensions for the reported fixture. `VisualizerCanvasViewportTest` adds unexecuted source cases for the reported dimensions and transposed axis, exact and rounded fit boundaries, the next Float scale, genuine overflow, pan, zoom, reset, both vertical alignments and the previous 396-high case. Existing viewport tests remain. Owner should rerun the focused test and the integrated regression and inspect affected viewports; no test or visual acceptance is claimed by this fix. R1 remains open and R2 suspended.

## `lesson_greedy_4` — Fractional Knapsack

Before: in the compact scene, the result heading and status could share a row, but `FractionalKnapsackSceneLayout.calculate` always placed the value 3 dp below the heading, even when the status extent was taller. That source geometry permits a status/value overlap. The owner separately reported clipping, scrolling and poor distribution; no measured viewport deficit was supplied.

After: when the heading and status are paired, the value starts 3 dp below the taller of the two; otherwise its prior position is retained. For compact scenes below 300 dp in viewport height, the gaps between item rows and columns are 4 dp rather than 8 dp. Column count still uses the original 8 dp criterion, so compact cards become wider rather than using text heights measured for a different column count. Capacity, item fields, selected fractions, result, scene labels and trace are unchanged. `FractionalKnapsackSceneTest` covers the unequal-height case and compact row/column gaps and item containment. These are targeted corrections, not a complete distribution correction. Owner: inspect the entire scene and details at all nine default steps, especially the partial and final results, landscape/portrait and enlarged font, checking all item values, capacity, fractions, result and controls without scroll.

Continuation: the decision header now uses the existing selected density for its internal and wrapped-row gaps: NORMAL remains 3 dp, COMPACT uses 2 dp, and VERY_COMPACT uses 1 dp. Header text, typography, complexity and Steps are unchanged. The existing terminal-details Compose fixture now checks all three modes without removing its prior text/bounds assertions. It remains unexecuted and does not prove scene or final-modal fit.

Further continuation — source schematic, not a rendering:

```text
BEFORE: [GREEDY DECISION]   [Complexity: O(N log N)]
        [decision badge]
AFTER, when width permits:
        [GREEDY DECISION] [decision badge] [Complexity: O(N log N)]
        Elements wrap individually when needed.
```

The former FlowRow contained a two-line decision Column and a separate complexity item. Its label and badge were therefore always vertically stacked. The FlowRow now contains those same three texts independently with the existing density-specific gap, preserving each text, color, size and weight. Their natural widths determine wrapping, so no particular device width or height saving is asserted. `FractionalKnapsackDetailsUiTest` adds an unexecuted wide-panel check for a shared label/badge row and full text bounds; the existing 160 dp terminal check remains. Owner: inspect the header in all steps, orientations and enlarged font alongside the scene and complete Steps, checking wrapping and complexity visibility.

Two trace explanations were shortened without removing a decision, value or qualification. Exact source templates:

- Sorted ratios, before: `Calculate value/weight ratio for each item and sort descending: ${sorted.map { "${it.name}: ${formatGreedyDecimal(it.ratio)}" }}. Highest ratio gives most value per weight unit.` After: `Calculate each value/weight ratio; sort descending: ${sorted.map { "${it.name}: ${formatGreedyDecimal(it.ratio)}" }}. Highest ratio gives most value per weight unit.`
- Fractional selection, before: `Take $pctStr (${formatGreedyDecimal(takenW)} / ${formatGreedyDecimal(item.weight)}) fraction of ${item.name}. Added weight ${formatGreedyDecimal(takenW)}, value ${formatGreedyDecimal(takenV)}. Capacity filled (0 remaining).` After: `Take $pctStr (${formatGreedyDecimal(takenW)} / ${formatGreedyDecimal(item.weight)}) of ${item.name}. Added weight ${formatGreedyDecimal(takenW)}, value ${formatGreedyDecimal(takenV)}. Capacity filled (0 remaining).`

`FractionalKnapsackTraceTest` checks the ordered ratios, reason, precise selected fraction, added weight/value and filled capacity. It remains unexecuted; no line-count or visual-fit result is inferred.

## `searching_2` — Linear Search and `searching_3` — Binary Search

Before: `SearchSortSceneLayout.calculate` reserved a 14 dp outer margin and 7 dp between 40 × 42 dp cells. Both owner-reported search scenes were too small; their Steps and Current Operation were acceptable.

After: search-cell mode uses 8 dp margins and 3 dp gaps; cells remain 40 × 42 dp in the natural scene. For N cells the natural width changes from `28 + 40N + 7(N−1)` dp to `16 + 40N + 3(N−1)` dp. The pointer band moves with its cells; values, indices, highlighting and the details panel are unchanged. This improves the available fit scale only when width or height was constraining it; it does not guarantee readability. Sorting bars use their original margins and gaps. `SearchSortSceneLayoutTest` checks both search sequences, cell separation and pointer placement. Owner: check initial, intermediate and terminal states in both orientations and enlarged font for legible values, indices and markers, with no clipping and unchanged details.

## `lesson_divide_conquer_1` — Divide & Conquer Fundamentals

Before: `DivideConquerSceneLayout` reserved 20 dp outer margins and 28 dp between sibling contours. The owner reported a small scene and labels.

After: outer margins are 12 dp and sibling contour separation is 20 dp; the same levels, nodes, labels, connections, 74 dp node height and phase/result elements remain. The default scene's bottom padding is 8 dp shorter and its width is reduced by the narrower contours/margins. `DivideConquerSceneLayoutTest` retains containment, overlap, edge-label and sequence checks and checks the new margins. Owner: inspect the complete tree, all levels, edge labels and result during forward/reverse playback in portrait/landscape and enlarged font; actual readability remains unverified.

## `lesson_divide_conquer_3` — Merge Sort Fundamentals

Before: the wrapping Current Operation header used a 15 sp badge, including the long terminal merged-array badge, above Steps. The owner accepted functionality but requested spacing and dimension improvements.

After: the badge and its width-measurement style are 13 sp; the existing FlowRow, Steps, complexity, arrays and animation remain. Existing `MergeFundamentals...` device regression sources exercise the adaptive panel and header. Owner: verify first/longest/terminal operations and complete details in both orientations, including the previous collapsed-pane case. No pane-width acceptance is claimed.

## `lesson_iteration_recursion_4` — Recursion Patterns and Trade-offs

Before: the auxiliary-space comparison had 12 dp outer padding, 8 dp between heading and content, 12 dp between four theory sections and 5 dp between each section heading and body. Owner reported landscape clipping. Steps were separately allocated above the comparison.

After: those dimensions are 6, 4, 6 and 3 dp respectively; the measured minimum heading budget uses the same 6 dp outer padding. All four headings and their teaching facts, including equal results and the JVM qualification, remain. At scale 1 the fixed vertical spacing decreases by 42 dp before reflow. The body wording is shortened as follows (complete original → complete revised):

- “Iteration reuses one accumulator and loop index for every pass. This fixed auxiliary state remains O(1), regardless of N.” → “One accumulator and loop index are reused on every pass; auxiliary space remains O(1) regardless of N.”
- “Each active recursive call allocates a stack frame. In this example, stack depth grows with N; frames are released as calls return.” → “Each active recursive call allocates a stack frame. Here stack depth grows with N; frames are released as calls return.”
- “Iteration and recursion compute the same sum while using different amounts of auxiliary memory.” → “Both compute the same sum using different amounts of auxiliary memory.”
- “The JVM does not generally perform automatic general-purpose tail-call optimization for standard recursive methods, so active stack frames remain allocated until their calls return.” → “The JVM does not generally perform automatic general-purpose tail-call optimization for standard recursive methods; active stack frames remain allocated until their calls return.”

`RecursionTradeoffsTheoryUiTest` checks all four headings/bodies and the scroll range in one 320 × 400 dp fixture. Owner: inspect first, longest and final steps in both orientations and enlarged font. The actual short-height allocation and scroll fallback remain unresolved.

Further continuation — source-grounded schematic, not a rendering:

```text
BEFORE: comparison title
        [bold heading]
        [body]
        ... four stacked sections in the existing scroll region
AFTER, only if measured normal text does not fit and all inline text does:
        comparison title
        [bold heading  body, wrapping naturally]
        ... all four sections, directly visible without that scroll region
OTHERWISE: original stacked scroll region remains
```

`RecursionTradeoffsTheoryRegion` measures both representations at the actual padded pane width using the rendered styles. The inline representation retains the same four headings, bodies, colors and 12 sp text; the heading and body are separated by two spaces and share the existing 17 sp body line height. It is selected only when the complete normal version exceeds the available height and the complete inline version fits; invalid measurements retain the existing fallback. The trace and scene are unchanged. `RecursionTradeoffsTraceTest` covers the selection boundary and exact combined wording; `RecursionTradeoffsTheoryUiTest` adds an unexecuted resize/bounds fixture. Owner: inspect the entire comparison and Steps together in the reported landscape case and with enlarged fonts, including all JVM qualification text. A no-fit case still needs owner measurements and an approved solution; this source change is not visual acceptance.

## `lesson_divide_conquer_4` — Merge Sort Implementation and Complexity

Before: `MergeSortFullDetailsAndStepsContent` placed the 9 sp `PLAYBACK DETAIL` heading above a separate row of equal-width Standard and Detailed buttons, separated by 6 dp. The owner reported landscape clipping and a small scene; Steps, Current Operation and time/space/buffer metadata follow the selector.

After: when the measured heading and both padded button labels fit, the same heading and buttons share one row, recovering the separate heading row and 6 dp gap for the content beneath. The buttons retain their 10 sp type, 4 dp horizontal / 6 dp vertical padding, equal weights, selection state and callbacks. If the measured width is insufficient, the original stacked arrangement remains. In either playback mode, when the measured longest Steps and operation plus all metadata fit the available body, their heights are reserved across that mode's sequence to keep the operation and metadata placement stable. Otherwise the existing allocation and bounded scroll paths remain. Measurements are cached text-only work; no trial panel subcomposition was added. `MergeSortFullPlaybackNavigationTest` covers both fit boundaries; `MergeSortFullSelectorUiTest` checks both controls, non-overlap, mode changes, and first/middle/last operation positions in fixtures. Owner: inspect Standard and Detailed from first through terminal steps in portrait/landscape and enlarged font, including explanation, operation, time, space, buffer and controls. The existing bounded scrolling and scene-fit limitations remain open.

Continuation: the stable direct allocation now evaluates the existing NORMAL, COMPACT and VERY_COMPACT StepsCard metrics in order, selecting the first complete measured mode that fits. Every candidate uses its own padding and header/section gaps; text sizes and content stay unchanged. All three metadata lines are remeasured with width-overflow rejection before a candidate can be selected. Candidate text measurement is lazy and cached for the selected mode and available pane; the original fallback remains if none fits. A source test covers mode preference and fit boundaries. Actual glyph, panel and scene fit still require the owner checks above.

`MergeSortFullSelectorUiTest` adds an unexecuted production-details fixture that shortens a measured normal panel and checks for a smaller Steps inset while the buffer metadata remains within the panel. It is not a full-modal fit test.

Further continuation — source schematic, not a rendering:

```text
BEFORE: TIME COMPLEXITY: O(N log N)
        SPACE COMPLEXITY: O(N)
        Auxiliary merge buffer stores up to N occurrences.
AFTER, only if the existing stacked candidate fails and the first two labels fit across:
        TIME COMPLEXITY: O(N log N)   SPACE COMPLEXITY: O(N)
        Auxiliary merge buffer stores up to N occurrences.
```

For each StepsCard density, Full Merge first tries the original three-line metadata layout, then the two-line version only if the measured unwrapped time and space labels and a 6 dp gap fit the pane. The unchanged buffer explanation remains below, and the actual row height is included in the selected-mode sequence envelope. Colors, text, font sizes, playback modes and existing no-fit fallback remain unchanged. `MergeSortFullPlaybackNavigationTest` covers candidate preference, and `MergeSortFullSelectorUiTest` adds unexecuted stacked-to-inline-to-compact and text-bounds assertions. Owner: inspect Standard and Detailed, including first, longest and final steps, both orientations and enlarged font; scene and full-modal fit remain unproven.

Four Full Merge trace explanations were shortened to reduce wrapping in the owner-reported clipped details. These are exact source templates; interpolated values still come from the trace. No event, range, tie rule, selected identity, value or complexity changed:

- Start note, before: `Full Merge Sort: Recursively divides the array down to singleton base cases, then merges sorted sub-lists back up.` After: `Merge Sort recursively splits the array into singleton base cases, then merges sorted sublists back up.` The existing `Input [...]` sentence remains appended.
- Merge start, before: `Both child ranges are sorted. Merge [${low}..${middle}) and [${middle}..${high}) into the auxiliary buffer before copying back.` After: `Both child ranges are sorted. Merge [${low}..${middle}) and [${middle}..${high}) into the auxiliary buffer, then copy back.`
- Equal-value write, before: `Equal values: take the LEFT occurrence ${chosen.identity} first to preserve stability, then write ${chosen.value} to buffer[${before.destination}].` After: `Equal values: take LEFT occurrence ${chosen.identity} first for stability; write ${chosen.value} to buffer[${before.destination}].`
- Terminal, before: `FULL MERGE SORT COMPLETE! Array fully sorted to [${working.joinToString { it.value.toString() }}]. Total Complexity: O(N log N) time, O(N) auxiliary space.` After: `MERGE SORT COMPLETE: array sorted to [${working.joinToString { it.value.toString() }}]. O(N log N) time; O(N) auxiliary space.`

`MergeSortFullTraceTest` adds unexecuted checks for the original input, sorted child ranges, buffer/copy-back sequence, stable LEFT occurrence and destination, final result and both complexity qualifications. Owner checks above remain required; shorter text alone does not establish fit.

## `lesson_hash_tables_4` — Applications, Trade-offs, and Practical Design: Range Query

The terminal explanation had a known long-content risk. Exact original: “BST Range Query: A balanced midpoint tree visits boundary keys 7 and 42 as well as matches {15, 18, 22}. Green marks matches; orange marks other visited keys. An appropriate traversal takes O(log N + k). Conclusion: Use BST when key ordering or range queries are required!”

Exact revised: “BST range [10..25]: A balanced midpoint tree visits boundary keys 7 and 42 and matches {15, 18, 22}. Green marks matches; orange marks other visited keys. An appropriate traversal takes O(log N + k). Use BST for ordered keys or range queries.”

The range is the existing trace range; all original comparison facts and qualifications remain. It is 242 rather than 272 characters, which does not prove a particular line count. Other scenarios and the scene are unchanged. `HashTableApplicationsSceneTest` checks the range, both boundary keys, matches, colors, complexity and recommendation. Owner: check the Range Query terminal step, both orientations and enlarged font, for complete explanation, result and Hash/BST comparison; the R2 fallback remains.

## `lesson_divide_conquer_5` — Quick Sort Fundamentals and Partitioning

Before: `QuickSortPartitionDetailsAndStepsContent` placed Steps above Current Operation with a Details button reserving at least 48 dp, followed by two metadata lines only when its allocation could accommodate them. In smaller allocations the existing branch can scroll essential text or require the dialog for metadata.

After: when the measured complete sequence fits at the current width and height, a direct layout shows the same Steps, Current Operation and both unchanged metadata lines, without the redundant button or dialog. The Steps and operation regions reserve the tallest measured texts across the sequence, preserving their positions during playback. Measurement uses actual card padding and header row/stack decisions and rejects overflow; it is a bounded, cached text-only pass, not trial subcomposition. If the sequence does not fit or measurement is invalid, the old layout and its known scroll/dialog limitations remain. `QuickSortPartitionSceneLayoutTest` covers the fit boundary; `QuickPartitionDetailsUiTest` covers all trace steps in a 360 × 600 dp fixture, direct metadata and operation position. Owner: inspect every partition step in portrait/landscape and enlarged font, particularly the longest explanation and metadata, and check pivot, boundaries and controls. The fixture and source do not establish device fit.

Continuation: that direct layout now tries the existing NORMAL, COMPACT and VERY_COMPACT StepsCard metrics in that order. Each candidate uses its actual horizontal/vertical padding, header gap and section gap; font sizes, explanation, operation and metadata are unchanged. The first complete sequence envelope that fits is retained for playback, and later modes are not measured if an earlier mode fits. A zero-width or invalid text measurement cannot authorize the direct layout. A source test covers preference and exact fit boundaries. The fallback still requires owner inspection; no particular device deficit or visual acceptance is claimed.

`QuickPartitionDetailsUiTest` also includes an unexecuted production-composable fixture that measures a normal layout, reduces the panel height just below its observed content boundary, and checks for a smaller Steps inset and unclipped metadata. It tests that targeted transition only, not the complete modal or every configuration.

Further continuation — source schematic, not a rendering:

```text
BEFORE: Steps → Current Operation → In-Place Partitioning
                                   Aux Space: O(1) in-place
AFTER, only if the existing stacked candidate does not fit and both labels fit in one row:
        Steps → Current Operation → In-Place Partitioning   Aux Space: O(1) in-place
```

At each existing StepsCard density the original two-line metadata candidate is tried first. If it does not fit, the same texts, colors and font sizes may share a row, but only when their measured unwrapped widths plus a 6 dp gap fit the actual pane width. The measured row height enters the same sequence-wide envelope; the operation and Steps reserves remain stable across playback. Invalid widths cannot select the inline layout, and the original fallback remains if neither form fits. `QuickSortPartitionSceneLayoutTest` covers the width boundary and candidate preference; `QuickPartitionDetailsUiTest` now exercises stacked-to-inline-to-compact transitions and trace playback. These sources are uncompiled and unexecuted. Owner: check both metadata labels, complete explanation, operation, scene and controls together at normal/enlarged font and in both orientations; the change does not establish full-modal fit.

## `lesson_divide_conquer_6` — Divide & Conquer Complexity and Trade-offs

Before: the scrollable details column showed Steps and Current Operation; a Details button reserved at least 48 dp and opened the scenario badge and explanatory analysis in a dialog. An earlier correction removed a 32 dp spacer after the operation; its fallback-path test is retained.

After: when the measured complete sequence for the selected balanced or unbalanced tree fits, the same Steps, operation, scenario badge and analysis appear directly in a non-scrollable column. Its Steps and operation heights reserve the largest sequence members. If the analysis explanation duplicates the current Steps explanation it is shown once; otherwise it is shown in full. The 48 dp Details control is absent in this fitting branch. The text-only sequence envelope is cached by width and styles; when it does not fit, the original scroll/dialog fallback remains. `TradeoffRecursionTreePresentationTest` checks the fit boundary; `DivideConquerTradeoffsDetailsUiTest` covers the old short fallback and a one-phase direct fixture. Owner: inspect both trees and their first, longest and final phases in portrait/landscape and enlarged font, with operation, analysis and controls simultaneously visible. No complete fit or acceptance is claimed.

Continuation: the direct layout now tries NORMAL, COMPACT and VERY_COMPACT StepsCard spacing in order, selecting the first whose full selected-tree sequence and analysis fit. Each mode's actual card padding and header/section gaps are measured; the same typography and educational text are retained. The candidate calculation is text-only, lazy and cached for the selected tree and pane. An unexecuted source test covers mode selection and boundary cases; the no-fit fallback and owner checks remain unchanged.

`DivideConquerTradeoffsDetailsUiTest` additionally exercises the normal-to-compact transition in an unexecuted one-phase fixture and checks that the analysis label remains inside its panel. It does not certify the full tree sequence or final modal.

No shortest-path structured allocation was reintroduced; the production-route ANR test remains. No visual acceptance or universal fit is asserted by this checkpoint.

The new matrix, Quick Partition, Full Merge and Trade-offs envelopes measure text for a finite sequence and cache results for the current width and typography. They do not subcompose every frame as candidate panels. Their cold-start and resize costs have not been measured; the owner should check responsiveness as well as layout. The existing structured Dijkstra, Topological Sort and Fractional Knapsack routes retain their prior candidate-search cost and incomplete descendant-fit limitations.
# R1 Trees recovery — partial source checkpoint

Owner rejected the prior Trees visuals. For Trees 1–4, before: the landscape body retains the FULL_WIDTH modal's existing distribution; Trees 2–4 put their selector above both panes. Steps and operation headings and secondary text inherit the Material line height; no local gaps precede operation or secondary text. After: the pane structure and selector positions are unchanged. Only the four Tree details opt into explicit 12/15sp Steps, 10/13sp operation heading, and 11/14sp secondary text; existing 13/16sp explanation and bold 14/17sp operation remain. Text and colors are preserved. All current Tree secondary entries use the 11sp default. The 4dp panel padding remains, with a 4dp operation gap and 4dp secondary-group gap included in reported height.

This is not the requested complete correction. No natural scene envelope, scenario-stable grouped reservation, selector relocation, fitting-branch scroll removal, production-modal descendant checks, or measured deficit has been established. `TreeSceneLayout` and both renderers incorporate viewport dimensions; those canvas dimensions cannot certify actual node/branch/badge/transition fit. Whole-panel scroll remains when the essential-plus-one-line threshold fails; otherwise secondary scrolling remains when the complete current group does not fit. Actual rendering and all tests remain unexecuted. VIS-001/009/017 and R1 remain open; see traceability for the four individual physical checklists. Arrays and other topics were not modified in this checkpoint.

# R1 Trees landscape allocation — source continuation

This entry supersedes the earlier Trees statement that selector placement and grouped sequence allocation were unchanged. Before: all four used the regular FULL_WIDTH body, with Trees 2–4 selectors above both panes; R2 fitting decisions used each current step rather than independent sequence maxima. After: all four opt into `TreeLandscapeBody`; Trees 2–4 put the unchanged selector above the left scene for a checked candidate and start the details at the top, while Fundamentals uses the full height on both sides and has no selector. Each card supplies the actual scenario and status sequence. The selector's measured height and modal spacing are subtracted once from scene height. No renderer topology, contours, sizes, gestures or animation were changed.

For candidate width W, the child and parent measure each production step at W minus the existing 8dp panel padding converted to pixels, taking independent maxima of Steps/explanation, operation and the full secondary group. They add the 8dp panel padding and two 4dp section gaps exactly once. The scene model runs the real general/binary layout without allocated viewport dimensions, expands bounds for node/branch strokes and actual measured value/badge boxes, and includes the two endpoint positions of adjacent transitions. It models the renderer's viewport-dependent canvas and AUTO_FIT at the candidate scene size. The preferred split is retained when it passes; otherwise a cached width search chooses a fitting text width only if scene scale remains 1.0. This source guard preserves existing glyph size; it is not an owner acceptance of readability or a new product requirement.

If the search or geometry is invalid, text cannot be shown within the searched maximum, glyphs extend outside the canvas, or the scene scale is below the floor, the safe landscape fallback puts the selector above both panes; the existing whole-panel or secondary scroll path may remain. Portrait still uses the prior adaptive allocation and can also scroll. No device-specific width, height, limiting step, scale or deficit has been measured. The observer exposes those inputs and the limiting text groups for an owner-run diagnosis; a null candidate alone is not proof of infeasibility. No runtime, visual or physical-device acceptance is claimed. Unit and production-modal test sources are uncompiled and unexecuted. The four physical checklists remain in traceability; R1, VIS-001/009/017 and the validated baseline are unchanged.

# R1 Trees portrait source continuation

The earlier statement that Trees portrait retains the adaptive allocator is superseded. Before: the selector was above the body and the modal used the generic 1.4:1 scene/details stack. After: the selector stays above the body and the Tree-only portrait hook measures the same complete scenario envelope used in landscape. It keeps the preferred 1.4:1 split when the details and scene pass, otherwise reserves the full details height and checks the remaining scene against the same geometry and a scale of 1.0. When no candidate is established it uses the old proportions and R2's scroll fallback. Other modal consumers retain their original portrait path. The fundamentals fixed-size portrait fixture is uncompiled and unexecuted; production portrait fit, enlarged fonts, fallback deficits and device acceptance remain open.

