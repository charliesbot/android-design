"""Checks version sync, CLI bootstrap scripts, and manifest validity across plugin/."""

import json
import os
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PLUGIN_DIR = ROOT / "plugin"
APP_MAIN_KT = ROOT / "app/app/src/main/kotlin/bot/charlies/androiddesign/preview/app/Main.kt"
ANTIGRAVITY_ALLOWED_KEYS = {
    "name",
    "displayName",
    "version",
    "description",
    "logo",
    "suggestedPrompts",
    "disabled",
}


class PluginManifestsTest(unittest.TestCase):
    def test_versions_and_manifests_stay_in_sync(self):
        agy_plugin = json.loads((PLUGIN_DIR / "plugin.json").read_text())
        version = agy_plugin["version"]
        self.assertEqual(set(agy_plugin) - ANTIGRAVITY_ALLOWED_KEYS, set())
        self.assertTrue((PLUGIN_DIR / agy_plugin["logo"]).is_file())
        self.assertTrue(1 <= len(agy_plugin["suggestedPrompts"]) <= 3)

        # The bootstrap script ships inside the explore skill, so every install route (plugin or
        # skills only) brings it, and it carries the version because a skills-only install has no
        # plugin.json. Claude Code's bin/ holds a wrapper that runs it. Windows is unsupported.
        skill_script = PLUGIN_DIR / "skills/android-design-explore/scripts/android-design-preview"
        self.assertTrue(skill_script.is_file())
        self.assertTrue(os.access(skill_script, os.X_OK), f"{skill_script.relative_to(ROOT)} must be executable")
        script_version = re.search(r'^VERSION="([^"]+)"$', skill_script.read_text(), re.MULTILINE)
        self.assertIsNotNone(script_version, "the bootstrap script must set VERSION")
        self.assertEqual(script_version.group(1), version)
        posix_bin = PLUGIN_DIR / "bin/android-design-preview"
        self.assertTrue(posix_bin.is_file())
        self.assertTrue(os.access(posix_bin, os.X_OK), "plugin/bin/android-design-preview must be executable")
        self.assertIn("skills/android-design-explore/scripts/android-design-preview", posix_bin.read_text())
        self.assertFalse((PLUGIN_DIR / "bin/android-design-preview.cmd").exists())

        # v4 Node MCP supervisor and v5 desktop Skiko / Wear port are retired.
        for removed in (
            PLUGIN_DIR / "scripts",
            ROOT / "supervisor",
            PLUGIN_DIR / "mcp_config.json",
            PLUGIN_DIR / ".mcp.json",
            PLUGIN_DIR / ".codex-plugin/mcp.json",
            ROOT / "app/wear",
            ROOT / "app/features/preview/desktop",
            ROOT / "scripts/package_release.py",
            ROOT / "scripts/test_package_release.py",
            ROOT / "scripts/sync_wear_compose.py",
            ROOT / "scripts/test_sync_wear_compose.py",
        ):
            self.assertFalse(removed.exists(), f"retired path should not exist: {removed.relative_to(ROOT)}")

        release_wf = (ROOT / ".github/workflows/release-previewer.yml").read_text(encoding="utf-8")
        for forbidden in ("workerJar", "package_release.py", "gh release create"):
            self.assertNotIn(forbidden, release_wf)
        self.assertIn('git tag "$TAG"', release_wf)

        # AppInfo.VERSION in Main.kt matches plugin version.
        main_kt = APP_MAIN_KT.read_text(encoding="utf-8")
        match = re.search(r'const val VERSION = "([^"]+)"', main_kt)
        self.assertIsNotNone(match, "AppInfo.VERSION not found in Main.kt")
        self.assertEqual(match.group(1), version)

        claude_plugin = json.loads((PLUGIN_DIR / ".claude-plugin/plugin.json").read_text())
        self.assertEqual(claude_plugin["name"], agy_plugin["name"])
        self.assertEqual(claude_plugin["version"], version)

        codex_plugin = json.loads((PLUGIN_DIR / ".codex-plugin/plugin.json").read_text())
        self.assertEqual(codex_plugin["name"], agy_plugin["name"])
        self.assertEqual(codex_plugin["version"], version)
        self.assertEqual(codex_plugin["skills"], "./skills/")
        self.assertNotIn("mcpServers", codex_plugin)

        claude_mkt = json.loads((ROOT / ".claude-plugin/marketplace.json").read_text())
        entry = claude_mkt["plugins"][0]
        self.assertEqual(entry["version"], version)
        # A relative source installs the checkout's own plugin/, so adding the marketplace from a
        # local clone (scripts/install_local_plugin.sh) installs local files, not GitHub's.
        self.assertEqual(entry["source"], "./plugin")

        codex_mkt = json.loads((ROOT / ".agents/plugins/marketplace.json").read_text())
        self.assertEqual(codex_mkt["plugins"][0]["version"], version)
        self.assertEqual(codex_mkt["plugins"][0]["source"], "./plugin")

        self.assertTrue((PLUGIN_DIR / "skills/android-design/SKILL.md").is_file())
        self.assertTrue((PLUGIN_DIR / "skills/android-design-explore/SKILL.md").is_file())

    def test_no_em_dashes_in_plugin(self):
        for path in PLUGIN_DIR.rglob("*"):
            if path.is_file() and path.suffix in {".md", ".json", ".svg", ""}:
                self.assertNotIn(
                    "\u2014",
                    path.read_text(encoding="utf-8"),
                    f"em-dash found in {path.relative_to(ROOT)}",
                )

    def test_finding_rule_references_resolve_to_real_skill_headings(self):
        layout_tree = (
            ROOT
            / "app/core/model/src/main/kotlin/bot/charlies/androiddesign/preview/model/LayoutTree.kt"
        ).read_text(encoding="utf-8")
        refs = re.findall(r'reference\s*=\s*"([^"]+)"', layout_tree)
        self.assertGreaterEqual(len(refs), 19)
        refs_dir = PLUGIN_DIR / "skills/android-design/references"

        def slugify(heading: str) -> str:
            text = heading.strip().lower()
            text = re.sub(r"[^a-z0-9 _-]", "", text)
            return text.replace(" ", "-")

        for ref in refs:
            file_name, anchor = ref.split("#", 1)
            target = refs_dir / file_name
            self.assertTrue(target.is_file(), f"Missing finding reference file: {target}")
            headings = {
                slugify(m.group(1))
                for m in re.finditer(r"^#{1,6}\s+(.+)$", target.read_text(encoding="utf-8"), re.M)
            }
            self.assertIn(anchor, headings, f"Missing anchor #{anchor} in {file_name} (have {sorted(headings)})")

    def test_internal_markdown_links_in_skills_resolve(self):
        skills_dir = PLUGIN_DIR / "skills"

        def slugify(heading: str) -> str:
            text = heading.strip().lower()
            text = re.sub(r"[^a-z0-9 _-]", "", text)
            return text.replace(" ", "-")

        for md in sorted(skills_dir.rglob("*.md")):
            text = md.read_text(encoding="utf-8")
            for m in re.finditer(r"\[[^\]]+\]\(([^)]+)\)", text):
                href = m.group(1)
                if href.startswith("http"):
                    continue
                if "#" in href:
                    path_part, anchor = href.split("#", 1)
                else:
                    path_part, anchor = href, None
                target = md if not path_part else (md.parent / path_part).resolve()
                self.assertTrue(target.is_file(), f"Broken link {href} in {md.relative_to(ROOT)}")
                if anchor:
                    headings = {
                        slugify(h.group(1))
                        for h in re.finditer(r"^#{1,6}\s+(.+)$", target.read_text(encoding="utf-8"), re.M)
                    }
                    self.assertIn(
                        anchor,
                        headings,
                        f"Missing anchor #{anchor} for link {href} in {md.relative_to(ROOT)}",
                    )


if __name__ == "__main__":
    unittest.main()


class BinWrapperTest(unittest.TestCase):
    def test_wrapper_runs_the_skill_script_through_a_symlink(self):
        # Older installs linked ~/.local/bin/android-design-preview to plugin/bin, so the wrapper must
        # find the skill script from its real location, not the link's folder.
        with tempfile.TemporaryDirectory() as tmp:
            link = Path(tmp) / "android-design-preview"
            link.symlink_to(PLUGIN_DIR / "bin/android-design-preview")
            env = dict(os.environ, ANDROID_DESIGN_PREVIEW_JAVA=str(Path(tmp) / "missing-java"))
            result = subprocess.run([str(link), "status"], capture_output=True, text=True, env=env)
        # Reaching the script ends in its JSON error (missing Java), never exec's 127.
        self.assertEqual(result.returncode, 3, result.stderr)
        self.assertIn('"ok":false', result.stdout)
        self.assertIn('"missing_java"', result.stdout)

