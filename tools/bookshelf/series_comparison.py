#!/usr/bin/env python3
"""Compare two catalogs over the same book IDs and write a self-contained HTML report."""
import argparse
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from html import escape
import json
from pathlib import Path


@dataclass
class Catalog:
    names: dict = field(default_factory=dict)
    members: dict = field(default_factory=lambda: defaultdict(set))

    def add(self, group, name, book_id):
        if group is None:
            return
        if group in self.names and self.names[group] != name:
            raise ValueError(f"Group {group!r} has more than one display name")
        self.names[group] = name
        self.members[group].add(book_id)


def read_books(path):
    books = {}
    with path.open(encoding="utf-8") as lines:
        for i, line in enumerate(lines, 1):
            if not line.strip():
                continue
            try:
                row = json.loads(line)
                book_id = row["id"]
                if not isinstance(book_id, str) or not book_id or book_id in books:
                    raise ValueError("missing or duplicate book ID")
                if not isinstance(row["title"], str):
                    raise ValueError("invalid title")
                for side in ("old", "new"):
                    group = row.get(side + "Group")
                    name = row.get(side + "Name")
                    if group is not None and (not isinstance(group, str) or not isinstance(name, str)):
                        raise ValueError(f"{side} group needs an ID and a display name")
                books[book_id] = row
            except (KeyError, TypeError, ValueError) as exc:
                raise ValueError(f"{path}:{i}: {exc}") from exc
    if not books:
        raise ValueError("Empty snapshot")
    return books


def compare_candidates(previous, current):
    if previous.keys() != current.keys():
        raise ValueError("Candidate replays contain different book IDs")
    rows = {}
    for book_id, row in current.items():
        prior = previous[book_id]
        for field in ("title", "author", "volumeOverride", "oldGroup", "oldName", "oldVolume", "oldAutoVolume"):
            if prior[field] != row[field]:
                raise ValueError(f"Different input or Android baseline for {book_id} ({field})")
        compared = dict(row)
        for field in ("Group", "Name", "Volume", "AutoVolume"):
            compared["old" + field] = prior["new" + field]
        rows[book_id] = compared
    return rows


def volume_change(old, new):
    if old == new:
        return "相同"
    if old is None:
        return "新增卷号"
    if new is None:
        return "清空卷号"
    return "改动卷号"


def membership_change(row, old, new):
    left, right = row.get("oldGroup"), row.get("newGroup")
    if left is None:
        return "相同" if right is None else "首次归组"
    if right is None:
        return "退出系列"
    if old.members[left] != new.members[right]:
        return "同组成员变化"
    if old.names[left] != new.names[right]:
        return "仅系列改名"
    return "相同"


def analyze(books):
    old, new = Catalog(), Catalog()
    graph = defaultdict(set)
    for book_id, row in books.items():
        left, right = row.get("oldGroup"), row.get("newGroup")
        old.add(left, row.get("oldName"), book_id)
        new.add(right, row.get("newName"), book_id)
        if left is not None and right is not None:
            graph["old", left].add(("new", right))
            graph["new", right].add(("old", left))

    # Each connected component contains all old and new groups joined by shared books.
    # Ungrouped books never connect unrelated series to one another.
    nodes = {("old", g) for g in old.members} | {("new", g) for g in new.members}
    components = []
    for start in sorted(nodes):
        if start not in nodes:
            continue
        nodes.remove(start)
        component = {start}
        pending = [start]
        while pending:
            neighbors = graph[pending.pop()] & nodes
            component.update(neighbors)
            nodes.difference_update(neighbors)
            pending.extend(neighbors)
        left = sorted((g for side, g in component if side == "old"), key=lambda g: (old.names[g], g))
        right = sorted((g for side, g in component if side == "new"), key=lambda g: (new.names[g], g))
        if not left:
            kind = "新建"
        elif not right:
            kind = "解散"
        elif len(left) > 1 and len(right) > 1:
            kind = "拆分并合并"
        elif len(left) > 1:
            kind = "合并"
        elif len(right) > 1:
            kind = "拆分"
        elif old.members[left[0]] != new.members[right[0]]:
            kind = "成员增减"
        elif old.names[left[0]] != new.names[right[0]]:
            kind = "仅改名"
        else:
            kind = "相同"
        components.append((kind, left, right))
    return old, new, components


def cell(text):
    return escape(str(text)) if text is not None else '<span class="muted">—</span>'


def base_volume(row, side):
    key = side + "AutoVolume"
    if key in row:
        return row[key]
    if row.get("volumeOverride") is None:
        return row.get(side + "Volume")
    return "未提供"


def number_cell(row, side):
    actual = row.get(side + "Volume")
    value = cell(actual)
    automatic = base_volume(row, side)
    if row.get("volumeOverride") is not None:
        value += '<small>自动 ' + cell(automatic) + '</small>'
    return value


def table(headings, body):
    return ('<div class="scroll"><table><thead><tr>'
            + ''.join(f'<th scope="col">{escape(label)}</th>' for label in headings)
            + '</tr></thead><tbody>' + body + '</tbody></table></div>')


def render(books, old, new, components, heading="系列与卷号对照"):
    counts = Counter()
    entries = []
    for key, row in sorted(books.items(), key=lambda pair: (pair[1]["title"].casefold(), pair[0])):
        member = membership_change(row, old, new)
        vol = volume_change(row.get("oldVolume"), row.get("newVolume"))
        manual = row.get("volumeOverride")
        changed_auto = (manual is not None and "oldAutoVolume" in row and "newAutoVolume" in row
                        and row["oldAutoVolume"] != row["newAutoVolume"])
        counts["归属 · " + member] += 1
        counts["卷号 · " + vol] += 1
        counts["手动覆盖"] += manual is not None
        counts["覆盖下的自动值变化"] += changed_auto
        flags = []
        if member != "相同":
            flags.append("membership")
        if vol != "相同":
            flags.append("volume")
        if changed_auto:
            flags.append("auto")
        counts["差异书籍"] += bool(flags)
        if manual is not None:
            flags.append("manual")
        if member == "首次归组":
            flags.append("first-group")
        if row.get("oldGroup") is None and row.get("newGroup") is None:
            flags.append("still-ungrouped")
        notes = [label for label in (member, vol) if label != "相同"]
        if changed_auto:
            notes.append("自动值变化")
        if manual is not None:
            notes.append(f'手动卷号 {manual or "留空"}')
        entries.append(
            f'<tr data-flags="{" ".join(flags)}"><td title="{escape(key, quote=True)}">'
            f'{cell(row["title"])}<small>{cell(row.get("author"))}</small></td>'
            f'<td>{cell(row.get("oldName") if row.get("oldGroup") is not None else None)}</td>'
            f'<td>{cell(row.get("newName") if row.get("newGroup") is not None else None)}</td>'
            f'<td>{number_cell(row, "old")}</td><td>{number_cell(row, "new")}</td>'
            f'<td>{cell(" · ".join(notes) or "相同")}</td></tr>'
        )

    def groups_cell(catalog, group_ids):
        return '<br>'.join(f'{cell(catalog.names[g])} <span class="muted">({len(catalog.members[g])})</span>'
                            for g in group_ids) or cell(None)

    parts = []
    for kind, left, right in components:
        if kind == "相同":
            continue
        transfers = []
        for g in left:
            for h in right:
                overlap = len(old.members[g] & new.members[h])
                if overlap:
                    transfers.append(f'{cell(old.names[g])} → {cell(new.names[h])} ({overlap})')
        before = set().union(*(old.members[g] for g in left))
        after = set().union(*(new.members[g] for g in right))
        if after - before:
            transfers.append(f'首次归组 {len(after - before)} 本')
        if before - after:
            transfers.append(f'退出系列 {len(before - after)} 本')
        if len(left) == 1 and len(right) == 1:
            transfers = [f'共同成员 {len(before & after)} 本'] + transfers[1:]
        order = {"拆分并合并": 0, "拆分": 1, "合并": 2, "解散": 3, "新建": 4, "成员增减": 5, "仅改名": 6}
        title = new.names[right[0]] if right else old.names[left[0]]
        parts.append((order[kind], title, f'<tr><td>{kind}</td><td>{groups_cell(old, left)}</td>'
                      f'<td>{groups_cell(new, right)}</td><td>{"<br>".join(transfers)}</td></tr>'))

    counts.update({f'结构 · {key}': value for key, value in Counter(k for k, _, _ in components).items()})
    old_members = sum(map(len, old.members.values()))
    new_members = sum(map(len, new.members.values()))
    old_volumes = sum(row.get("oldVolume") is not None for row in books.values())
    new_volumes = sum(row.get("newVolume") is not None for row in books.values())
    cards = [
        ("书籍", len(books)), ("发现差异", counts["差异书籍"]),
        ("系列", f"{len(old.members)} → {len(new.members)}"), ("归组书籍", f"{old_members} → {new_members}"),
        ("有卷号", f"{old_volumes} → {new_volumes}"),
    ]
    metrics = ''.join(f'<div class="metric"><span>{label}</span><strong>{value}</strong></div>'
                      for label, value in cards)
    group_summary = ' · '.join(
        f'{label} {counts["结构 · "+label]}' for label in ("新建", "解散", "拆分", "合并", "拆分并合并", "成员增减", "仅改名")
    )
    summary = ' · '.join(f'{label} {counts["归属 · "+label]} 本' for label in ("首次归组", "退出系列", "同组成员变化", "仅系列改名"))
    summary += '<br>' + ' · '.join(f'{label} {counts["卷号 · "+label]} 本' for label in ("新增卷号", "清空卷号", "改动卷号"))
    summary += f'<br>有手动覆盖 {counts["手动覆盖"]} 本，覆盖下的自动值变化 {counts["覆盖下的自动值变化"]} 本'
    structure = table(["关系", "旧系列（本）", "新系列（本）", "成员去向（本）"],
                      ''.join(part[2] for part in sorted(parts)))
    details = table(["书名 / 作者", "旧系列", "新系列", "旧卷号", "新卷号", "差异"],
                    ''.join(entries))
    document = PAGE.replace("<!--heading-->", escape(heading)).replace("<!--metrics-->", metrics).replace("<!--summary-->", summary).replace("<!--groups-->", group_summary)
    # Insert reader data last, in one pass, so a book containing a marker remains literal.
    prefix, tail = document.split("<!--structure-->")
    middle, suffix = tail.split("<!--books-->")
    return prefix + structure + middle + details + suffix, cards, counts


PAGE = """<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title><!--heading--></title>
<style>
:root{color-scheme:light dark;font-family:Inter,Roboto,system-ui,sans-serif;line-height:1.6}
body{margin:0 auto;max-width:88rem;padding:1.4rem clamp(1rem,4vw,3rem) 4rem}
h1,h2{line-height:1.25}h1{font-size:1.8rem}h2{font-size:1.25rem;margin-top:2rem}
.metrics{display:flex;flex-wrap:wrap;gap:1rem 2rem}.metric{display:grid}.metric strong{font-size:1.35rem}
small,.muted,.metric span{opacity:.72}small{display:block}.scroll{overflow:auto}
table{width:100%;border-collapse:collapse;text-align:left;font-size:.9rem}
th,td{padding:.5rem .7rem;vertical-align:top;border-bottom:1px solid #8886}
th{white-space:nowrap}td:first-child{min-width:11rem}#books td:first-child{width:29%}
.controls{display:flex;gap:.8rem;flex-wrap:wrap;align-items:center;margin:1rem 0}
input,select{font:inherit;padding:.25rem .4rem}summary{cursor:pointer}details{margin-top:1.5rem}
</style>
<h1><!--heading--></h1><div class="metrics"><!--metrics--></div><p><!--summary--></p>
<details><summary>系列拆分、合并与成员流向</summary>
<p><!--groups--></p><p>按共同书籍连接新旧系列。新建组的成员在旧目录中均未归组。解散组的成员在新目录中均未归组。一个系列同时拆分到多个新组，且其中有新组接收其他旧组的成员时，记作“拆分并合并”。旧组成员全部相同、只有显示名称变化时，记作“仅改名”。</p>
<!--structure--></details>
<h2>逐书对照</h2>
<p>“同组成员变化”也包括留在原系列、但同伴加入或离开的书。“旧卷号”和“新卷号”显示应用手动覆盖后的值。</p>
<div class="controls"><label>筛选 <select id="filter"><option value="changes">全部差异</option>
<option value="membership">系列变化</option><option value="volume">卷号变化</option>
<option value="first-group">首次归组</option><option value="still-ungrouped">新旧均未归组</option>
<option value="auto">覆盖下的自动值变化</option><option value="manual">含手动卷号</option>
<option value="all">全部书籍</option></select></label><label>查找 <input id="search" type="search" placeholder="书名、作者、系列"></label>
<output id="count" aria-live="polite"></output></div>
<section id="books"><!--books--></section>
<script>
const rows=Array.from(document.querySelectorAll('#books tbody tr'));
const filter=document.getElementById('filter'), search=document.getElementById('search');
function refresh(){
  const query=search.value.normalize('NFKC').trim().toLocaleLowerCase();let visible=0;
  for(const row of rows){
    const flags=row.dataset.flags.split(' ');
    const matches=filter.value==='all'||(filter.value==='changes'
      ?flags.some(f=>['membership','volume','auto'].includes(f)):flags.includes(filter.value));
    row.hidden=!(matches&&row.textContent.normalize('NFKC').toLocaleLowerCase().includes(query));
    if(!row.hidden)visible++;
  }
  document.getElementById('count').textContent=visible+' 本';
}
filter.addEventListener('change',refresh);search.addEventListener('input',refresh);refresh();
</script></html>"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--previous", type=Path, help="Compare with another candidate replay of the same snapshot")
    args = parser.parse_args()
    books = read_books(args.input)
    heading = "现行 Android 与本次候选"
    if args.previous is not None:
        books = compare_candidates(read_books(args.previous), books)
        heading = "上一版候选与本次候选"
    document, metrics, counts = render(books, *analyze(books), heading=heading)
    args.output.write_text(document, encoding="utf-8")
    print('\n'.join(f"{label}: {value}" for label, value in metrics))
    print(json.dumps(dict(sorted(counts.items())), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
