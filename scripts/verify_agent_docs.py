"""Check that the documentation a contributor is sent to still names things that exist.

Usage: python3 -I scripts/verify_agent_docs.py [repository root, default: the current directory]

It reads the tracked files (git ls-files) and checks:

1. Links: every relative Markdown link in the checked files leads to a tracked file or directory, and every
   #anchor to a heading of the Markdown file it names.
2. Names in backticks: a name that looks like a path inside the repository is a tracked file or directory, or the
   end of one (a source file's extension may be left out); a class-like name (CamelCase) appears in a tracked file
   that is not Markdown. A path outside the repository, such as a sibling checkout, is not checked.
3. Commands: in the fenced blocks of AGENTS.md, every scripts/... path exists and every --flag after it is read
   by that script.
4. llms.txt: it is a plain index (a "# " title, a "> " summary, "## " sections of "- [title](link): text"
   items) whose links resolve; every tracked Markdown file is listed in it or allowed to be left out; every link of
   AGENTS.md's "Start here" section is listed.
5. docs-site/llms.txt, where there is a docs site: it lists exactly the site's pages, each at the URL its
   permalink gives (url + baseurl + permalink).

The checked files are AGENTS.md, CLAUDE.md, README.md, CONTRIBUTING.md, VERSIONING.md, every Markdown file under
docs/ and every README.md below the root, except docs-site/ and .github/. Names that are right but are not files
here, and files the checks leave alone, are listed in scripts/agent-docs-allowlist.txt:

    name <text>          a name in backticks that is right but resolves to nothing tracked here
    unchecked <glob>     a Markdown file whose names in backticks are not checked (other libraries' names);
                         its links still are
    unlisted <glob>      a tracked Markdown file that llms.txt does not list
"""

import fnmatch
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
ALLOWLIST = ROOT / "scripts" / "agent-docs-allowlist.txt"

PATH_EXTENSIONS = (".md", ".sh", ".py", ".kts", ".toml", ".properties", ".xml", ".json", ".yml", ".yaml", ".scala",
                   ".java", ".kt", ".sbt", ".mill", ".txt", ".conf", ".gradle", ".csv")
SOURCE_EXTENSIONS = (".java", ".kt", ".scala")
NOT_PATHS = ("~", "http:", "https:", "/", "$", "-")
# Words that keep llms.txt an index of the documentation and nothing else.
INDEX_ONLY = re.compile(r"\b(agents?|AI|LLMs?|Claude|Codex|Copilot|ChatGPT|assistants?|prompts?)\b", re.IGNORECASE)
LLMS_ITEM = re.compile(r"^- \[[^\]]+\]\(([^)\s]+)\)(: .+)?$")

failures = []


def fail(message):
    failures.append(message)


def tracked_files():
    output = subprocess.run(["git", "-C", str(ROOT), "ls-files", "-z"], check=True, capture_output=True).stdout
    return sorted(name for name in output.decode("utf-8").split("\0") if name and (ROOT / name).is_file())


def read_allowlist():
    allowed = {"name": set(), "unchecked": [], "unlisted": []}
    if not ALLOWLIST.exists():
        return allowed
    for number, line in enumerate(ALLOWLIST.read_text(encoding="utf-8").splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        kind, _, value = line.partition(" ")
        if kind not in allowed or not value.strip():
            fail(f"{ALLOWLIST.relative_to(ROOT)}:{number}: expected 'name', 'unchecked' or 'unlisted' and a value")
            continue
        if kind == "name":
            allowed[kind].add(value.strip())
        else:
            allowed[kind].append(value.strip())
    return allowed


def matches(path, globs):
    return any(fnmatch.fnmatchcase(path, glob) for glob in globs)


def checked_files(files, allowed):
    chosen = []
    for name in files:
        if not name.endswith(".md") or name.startswith(("docs-site/", ".github/")):
            continue
        if name in ("AGENTS.md", "CLAUDE.md", "README.md", "CONTRIBUTING.md", "VERSIONING.md") \
                or name.startswith("docs/") or name.endswith("/README.md"):
            chosen.append(name)
    return chosen


def slug(heading):
    text = heading.strip().lower().replace("`", "")
    text = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", text)
    text = re.sub(r"[^\w\- ]", "", text)
    return text.replace(" ", "-")


def anchors(text):
    found, seen, fenced = set(), {}, False
    for line in text.splitlines():
        if line.lstrip().startswith("```"):
            fenced = not fenced
            continue
        if fenced:
            continue
        heading = re.match(r"^#{1,6}\s+(.*?)\s*#*$", line)
        if heading:
            base = slug(heading.group(1))
            count = seen.get(base, 0)
            seen[base] = count + 1
            found.add(base if count == 0 else f"{base}-{count}")
        found.update(re.findall(r'<a\s+(?:name|id)="([^"]+)"', line))
    return found


def split(text):
    """The prose lines and the fenced blocks of a Markdown text, with their line numbers."""
    prose, blocks, block, fenced = [], [], [], False
    for number, line in enumerate(text.splitlines(), 1):
        if line.lstrip().startswith("```"):
            if fenced:
                blocks.append(block)
                block = []
            fenced = not fenced
            continue
        (block if fenced else prose).append((number, line))
    return prose, blocks


def normalise(path):
    parts = []
    for part in path.split("/"):
        if part == "..":
            if not parts:
                return None
            parts.pop()
        elif part not in ("", "."):
            parts.append(part)
    return "/".join(parts)


class Repository:
    def __init__(self, files):
        self.files = set(files)
        self.directories = set()
        for name in files:
            parts = name.split("/")[:-1]
            for end in range(1, len(parts) + 1):
                self.directories.add("/".join(parts[:end]))
        self.stems = {pathlib.PurePosixPath(name).stem for name in files}
        self.words = set()
        for name in files:
            if name.endswith(".md"):
                continue
            try:
                text = (ROOT / name).read_text(encoding="utf-8")
            except (OSError, UnicodeDecodeError):
                continue
            self.words.update(re.findall(r"[A-Za-z_][A-Za-z0-9_]{2,}", text))

    def exists(self, path):
        return path in self.files or path in self.directories

    def ends(self, path):
        suffixes = ["/" + path] + ["/" + path + extension for extension in SOURCE_EXTENSIONS]
        return any(name.endswith(tuple(suffixes)) for name in self.files) \
            or any(d.endswith("/" + path) for d in self.directories)

    def link_target(self, document, target):
        """The tracked path a relative link leads to, or None."""
        path = target.split("#", 1)[0]
        if not path:
            return document
        resolved = normalise((pathlib.PurePosixPath(document).parent / path).as_posix())
        if resolved is not None and self.exists(resolved.rstrip("/")):
            return resolved.rstrip("/")
        return None


def check_links(repository, document, prose):
    for number, line in prose:
        for target in re.findall(r"\]\(([^)\s]+)\)", re.sub(r"`[^`]*`", "", line)):
            if target.startswith(("http://", "https://", "mailto:")):
                continue
            resolved = repository.link_target(document, target)
            if resolved is None:
                fail(f"{document}:{number}: the link {target} leads to no tracked file or directory")
                continue
            anchor = target.partition("#")[2]
            if anchor and resolved.endswith(".md") and resolved in repository.files:
                if anchor not in anchors((ROOT / resolved).read_text(encoding="utf-8")):
                    fail(f"{document}:{number}: the link {target} names a heading that {resolved} does not have")


def check_names(repository, document, prose, allowed):
    directory = pathlib.PurePosixPath(document).parent
    for number, line in prose:
        for token in re.findall(r"`([^`\n]+)`", line):
            if token in allowed["name"] or token.startswith(NOT_PATHS):
                continue
            if re.search(r"[\s<>*$=(){}:,\"'|\[\]]", token) or "..." in token or "…" in token:
                continue
            name = token[2:] if token.startswith("./") else token
            name = name.rstrip("/")
            if re.fullmatch(r"[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*){2,}", name):
                continue  # a package name, such as io.github.frikit.rdg.scala
            if "/" in name or name.endswith(PATH_EXTENSIONS):
                if not re.fullmatch(r"[\w.@+-]+(/[\w.@+-]+)*", name) or not pathlib.PurePosixPath(name).stem.strip("."):
                    continue
                if name.startswith("../"):
                    continue  # outside the repository, such as a sibling checkout
                relative = normalise((directory / name).as_posix())
                if repository.exists(name) or (relative and repository.exists(relative)) or repository.ends(name):
                    continue
                fail(f"{document}:{number}: `{token}` is not a tracked path here (or list it as a name in "
                     f"{ALLOWLIST.relative_to(ROOT)})")
            elif re.fullmatch(r"@?[A-Z][a-z0-9]+(?:[A-Z][A-Za-z0-9]*)+", name):
                bare = name.lstrip("@")
                if bare not in repository.words and bare not in repository.stems:
                    fail(f"{document}:{number}: `{token}` appears in no tracked source, build or script file (or "
                         f"list it as a name in {ALLOWLIST.relative_to(ROOT)})")


def check_commands(repository, document, blocks):
    for block in blocks:
        for number, line in block:
            code = line.split(" #", 1)[0]
            for script in re.findall(r"(?:\./)?(scripts/[\w./-]+\w)", code):
                if script not in repository.files:
                    fail(f"{document}:{number}: the command names {script}, which is not tracked")
                    continue
                body = (ROOT / script).read_text(encoding="utf-8", errors="replace")
                after = re.split(r"&&|\||;", code.split(script, 1)[1])[0]
                for flag in re.findall(r"(?<![\w-])(--[a-z][\w-]*)", after):
                    if flag not in body:
                        fail(f"{document}:{number}: {script} does not read {flag}")


def section_links(text, title):
    """The relative links of one '## ' section of a Markdown text."""
    links, inside = [], False
    for line in text.splitlines():
        if line.startswith("## "):
            inside = line[3:].strip().lower() == title.lower()
            continue
        if inside:
            links += [t for t in re.findall(r"\]\(([^)\s]+)\)", line) if not t.startswith(("http:", "https:"))]
    return links


def check_index(repository, files, allowed):
    index = ROOT / "llms.txt"
    if not index.exists():
        fail("llms.txt: missing; it indexes the repository's documentation")
        return
    lines = index.read_text(encoding="utf-8").splitlines()
    if not lines or not lines[0].startswith("# "):
        fail("llms.txt:1: the first line is the '# ' title")
    if len(lines) < 3 or not lines[2].startswith("> "):
        fail("llms.txt:3: the summary is a '> ' line after the title and a blank line")
    listed = set()
    for number, line in enumerate(lines, 1):
        word = INDEX_ONLY.search(line.replace("AGENTS.md", ""))
        if word:
            fail(f"llms.txt:{number}: the index lists the documentation and says nothing else: '{word.group(0)}'")
        if number <= 3 or not line.strip() or line.startswith("## "):
            continue
        item = LLMS_ITEM.match(line)
        if not item:
            fail(f"llms.txt:{number}: expected a '## ' section or a '- [title](link): text' item")
            continue
        target = item.group(1)
        if target.startswith(("http://", "https://")):
            continue
        resolved = repository.link_target("llms.txt", target)
        if resolved is None:
            fail(f"llms.txt:{number}: the link {target} leads to no tracked file")
        else:
            listed.add(resolved)
    for name in files:
        if name.endswith(".md") and name not in listed and not matches(name, allowed["unlisted"]):
            fail(f"llms.txt: {name} is not listed (or list it as unlisted in {ALLOWLIST.relative_to(ROOT)})")
    agents = ROOT / "AGENTS.md"
    if agents.exists():
        for target in section_links(agents.read_text(encoding="utf-8"), "Start here"):
            resolved = repository.link_target("AGENTS.md", target)
            if resolved is not None and resolved.endswith(".md") and resolved not in listed:
                fail(f"llms.txt: {resolved}, a 'Start here' target of AGENTS.md, is not listed")


def front_matter(text):
    if not text.startswith("---\n"):
        return {}
    end = text.find("\n---", 4)
    values = {}
    for line in text[4:end].splitlines():
        key, _, value = line.partition(":")
        values[key.strip()] = value.strip().strip("'\"")
    return values


def check_site_index(files):
    config = ROOT / "docs-site" / "_config.yml"
    if not config.exists():
        return
    index = ROOT / "docs-site" / "llms.txt"
    if not index.exists():
        fail("docs-site/llms.txt: missing; it indexes the site's pages")
        return
    settings = front_matter("---\n" + config.read_text(encoding="utf-8") + "\n---")
    site = settings.get("url", "").rstrip("/") + settings.get("baseurl", "").rstrip("/")
    expected = set()
    for name in files:
        if name.startswith("docs-site/") and name.endswith(".md"):
            permalink = front_matter((ROOT / name).read_text(encoding="utf-8")).get("permalink")
            if permalink:
                expected.add(site + permalink)
    lines = index.read_text(encoding="utf-8").splitlines()
    given = set()
    for number, line in enumerate(lines, 1):
        if INDEX_ONLY.search(line):
            fail(f"docs-site/llms.txt:{number}: the index lists the pages and says nothing else")
        item = LLMS_ITEM.match(line)
        if item:
            given.add(item.group(1))
    for url in sorted(expected - given):
        fail(f"docs-site/llms.txt: the page {url} is not listed")
    for url in sorted(given - expected):
        fail(f"docs-site/llms.txt: {url} is not the URL of a page of the site")


def main():
    files = tracked_files()
    allowed = read_allowlist()
    repository = Repository(files)
    documents = checked_files(files, allowed)
    for document in documents:
        prose, blocks = split((ROOT / document).read_text(encoding="utf-8"))
        check_links(repository, document, prose)
        if not matches(document, allowed["unchecked"]):
            check_names(repository, document, prose, allowed)
        if document == "AGENTS.md":
            check_commands(repository, document, blocks)
    check_index(repository, files, allowed)
    check_site_index(files)
    if failures:
        for message in failures:
            print(message, file=sys.stderr)
        sys.exit(f"{len(failures)} documentation names do not resolve.")
    print(f"Documentation names verified: {len(documents)} files, their links, names and commands, and llms.txt.")


if __name__ == "__main__":
    main()
