"""Exercise the exact deletion snippets in the lesson; requires Python, C++17 and a JDK.

Run separately from Gradle: python -m unittest discover -s tests -p test_bst_deletion_snippets.py
The C++ and Java checks are reported as skipped when their toolchains are unavailable.
"""

import contextlib
import io
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest


LESSON = Path(__file__).resolve().parents[1] / "shared/src/commonMain/composeResources/files/lessons/lesson_trees_4.md"


def snippet(language):
    section = LESSON.read_text(encoding="utf-8").split("### Code Example: BST Deletion", 1)[1]
    matches = re.findall(r"```" + re.escape(language) + r"\s*\n(.*?)\n```", section, re.DOTALL)
    if len(matches) != 1:
        raise AssertionError(f"Expected exactly one {language} deletion block, found {len(matches)}")
    return matches[0]


def run(command, cwd):
    return subprocess.run(command, cwd=cwd, check=True, capture_output=True, text=True, timeout=30)


class BstDeletionSnippetsTest(unittest.TestCase):
    def test_python_deletion_cases(self):
        namespace = {}
        with contextlib.redirect_stdout(io.StringIO()) as output:
            exec(compile(snippet("python"), str(LESSON), "exec"), namespace)
        self.assertEqual("[5, 12, 15]", output.getvalue().strip())
        Node, remove, inorder = (namespace[name] for name in ("Node", "remove", "inorder"))
        root = Node(10)
        root.left, root.right = Node(5), Node(15)
        root.right.left = Node(12)
        root.right.left.right = Node(13)
        for key, expected in [(99, [5, 10, 12, 13, 15]), (5, [10, 12, 13, 15]),
                              (15, [10, 12, 13]), (10, [12, 13]), (12, [13]), (13, [])]:
            root = remove(root, key)
            self.assertEqual(expected, inorder(root), f"after deleting {key}")
        self.assertIsNone(remove(None, 42))
        root = Node(10)
        root.left, root.right = Node(5), Node(15)
        root.right.left = Node(12)
        root.right.left.right = Node(13)
        root = remove(root, 10)
        self.assertEqual([5, 12, 13, 15], inorder(root))
        self.assertEqual(12, root.val)
        self.assertEqual(13, root.right.left.val)
        root = Node(20)
        root.left, root.right = Node(10), Node(30)
        root.left.left, root.left.right = Node(5), Node(15)
        root.left.right.left = Node(12)
        root = remove(root, 10)
        self.assertEqual([5, 12, 15, 20, 30], inorder(root))

    @unittest.skipUnless(shutil.which("g++") or shutil.which("clang++"), "C++17 compiler unavailable")
    def test_cpp_deletion_cases(self):
        harness = r'''
#include <cassert>
#include <vector>
void collect(Node* n, std::vector<int>& out) {
    if (!n) return; collect(n->left, out); out.push_back(n->val); collect(n->right, out);
}
void check(Node* n, std::vector<int> expected) { std::vector<int> actual; collect(n, actual); assert(actual == expected); }
int main() {
    Node* r = new Node(10); r->left = new Node(5); r->right = new Node(15);
    r->right->left = new Node(12); r->right->left->right = new Node(13);
    r = remove(r, 99); check(r, {5,10,12,13,15});
    r = remove(r, 5); check(r, {10,12,13,15});
    r = remove(r, 15); check(r, {10,12,13});
    r = remove(r, 10); check(r, {12,13});
    r = remove(r, 12); check(r, {13}); r = remove(r, 13); assert(!r);
    assert(!remove(nullptr, 42));
    r = new Node(10); r->left = new Node(5); r->right = new Node(15);
    r->right->left = new Node(12); r->right->left->right = new Node(13);
    r = remove(r, 10); check(r, {5,12,13,15}); assert(r->val == 12 && r->right->left->val == 13); clear(r);
    r = new Node(20); r->left = new Node(10); r->right = new Node(30);
    r->left->left = new Node(5); r->left->right = new Node(15); r->left->right->left = new Node(12);
    r = remove(r, 10); check(r, {5,12,15,20,30}); clear(r);
}
'''
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / "check.cpp").write_text("#define main lesson_main\n" + snippet("cpp") + "\n#undef main\n" + harness, encoding="utf-8")
            compiler = shutil.which("g++") or shutil.which("clang++")
            binary = path / ("check.exe" if os.name == "nt" else "check")
            example = path / ("example.exe" if os.name == "nt" else "example")
            (path / "example.cpp").write_text(snippet("cpp"), encoding="utf-8")
            run([compiler, "-std=c++17", "example.cpp", "-o", str(example)], path)
            self.assertEqual("5 12 15", run([str(example)], path).stdout.strip())
            run([compiler, "-std=c++17", "check.cpp", "-o", str(binary)], path)
            run([str(binary)], path)

    @unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK unavailable")
    def test_java_deletion_cases(self):
        harness = r'''
class Check {
    static void collect(DeleteExample.Node n, java.util.List<Integer> out) {
        if (n == null) return; collect(n.left, out); out.add(n.val); collect(n.right, out);
    }
    static void check(DeleteExample.Node n, Integer... expected) {
        java.util.List<Integer> actual = new java.util.ArrayList<>(); collect(n, actual);
        if (!actual.equals(java.util.Arrays.asList(expected))) throw new AssertionError(actual);
    }
    public static void main(String[] args) {
        DeleteExample.Node r = new DeleteExample.Node(10);
        r.left = new DeleteExample.Node(5); r.right = new DeleteExample.Node(15);
        r.right.left = new DeleteExample.Node(12); r.right.left.right = new DeleteExample.Node(13);
        r = DeleteExample.remove(r, 99); check(r, 5,10,12,13,15);
        r = DeleteExample.remove(r, 5); check(r, 10,12,13,15);
        r = DeleteExample.remove(r, 15); check(r, 10,12,13);
        r = DeleteExample.remove(r, 10); check(r, 12,13);
        r = DeleteExample.remove(r, 12); check(r, 13);
        r = DeleteExample.remove(r, 13); if (r != null || DeleteExample.remove(null, 42) != null) throw new AssertionError();
        r = new DeleteExample.Node(10); r.left = new DeleteExample.Node(5); r.right = new DeleteExample.Node(15);
        r.right.left = new DeleteExample.Node(12); r.right.left.right = new DeleteExample.Node(13);
        r = DeleteExample.remove(r, 10); check(r, 5,12,13,15);
        if (r.val != 12 || r.right.left.val != 13) throw new AssertionError();
        r = new DeleteExample.Node(20); r.left = new DeleteExample.Node(10); r.right = new DeleteExample.Node(30);
        r.left.left = new DeleteExample.Node(5); r.left.right = new DeleteExample.Node(15); r.left.right.left = new DeleteExample.Node(12);
        r = DeleteExample.remove(r, 10); check(r, 5,12,15,20,30);
    }
}
'''
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / "Check.java").write_text(snippet("java") + "\n" + harness, encoding="utf-8")
            run([shutil.which("javac"), "Check.java"], path)
            self.assertEqual("5 12 15", run([shutil.which("java"), "-cp", str(path), "DeleteExample"], path).stdout.strip())
            run([shutil.which("java"), "-cp", str(path), "Check"], path)


if __name__ == "__main__":
    unittest.main()
