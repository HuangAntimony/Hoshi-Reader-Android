use quick_xml::{Reader, events::Event};
use rbook::Epub;
use rbook::epub::toc::EpubTocEntry;
use roxmltree::{Document, Node};

use crate::TocNode;

const EPUB_NAMESPACE: &str = "http://www.idpf.org/2007/ops";

pub(super) fn corrected_entries(epub: &Epub, root: &EpubTocEntry<'_>) -> Option<Vec<TocNode>> {
    if !root.version().is_epub3() {
        return None;
    }

    // rbook supplies the selected TOC, resolved links and hierarchy. Read the same
    // manifest resource to recover markup that its flattened labels no longer have.
    let mut source = epub.manifest().by_property("nav").next()?.read_str().ok()?;
    strip_doctype(&mut source);
    let document = Document::parse(&source).ok()?;
    let nav = document.descendants().rfind(|node| {
        node.has_tag_name("nav")
            && node
                .attribute_node((EPUB_NAMESPACE, "type"))
                .is_some_and(|kind| {
                    &source[kind.range_qname()] == "epub:type"
                        && kind.value().split(' ').next() == Some("toc")
                })
    })?;
    match_children(root, nav.children().find(|node| node.has_tag_name("ol")))
}

fn strip_doctype(source: &mut String) {
    // Skip the declaration without processing its DTD. Unresolved entities still cause fallback.
    let mut reader = Reader::from_str(source);
    loop {
        let start = reader.buffer_position() as usize;
        match reader.read_event() {
            Ok(Event::DocType(_)) => {
                let end = reader.buffer_position() as usize;
                source.replace_range(start..end, "");
                return;
            }
            Ok(Event::Decl(_) | Event::Comment(_) | Event::PI(_) | Event::Text(_)) => {}
            _ => return,
        }
    }
}

fn match_children(parent: &EpubTocEntry<'_>, list: Option<Node<'_, '_>>) -> Option<Vec<TocNode>> {
    let Some(list) = list else {
        return parent.is_empty().then(Vec::new);
    };
    let items = list.children().filter(Node::is_element);
    if items.clone().count() != parent.len() {
        return None;
    }
    parent.iter().zip(items).map(match_entry).collect()
}

fn match_entry((entry, item): (EpubTocEntry<'_>, Node<'_, '_>)) -> Option<TocNode> {
    if !item.has_tag_name("li") {
        return None;
    }
    let mut elements = item.children().filter(Node::is_element);
    let title = elements.next()?;
    let list = elements.next();
    if elements.next().is_some() || list.is_some_and(|node| !node.has_tag_name("ol")) {
        return None;
    }
    let id = match title.tag_name().name() {
        "a" => title.attribute("id"),
        "span" => item.attribute("id"),
        _ => return None,
    };
    if entry.id() != id
        || entry.href_raw().as_ref().map(|href| href.as_str()) != title.attribute("href")
    {
        return None;
    }

    Some(TocNode {
        label: without_ruby_annotations(title).unwrap_or_else(|| entry.label().to_owned()),
        href: entry.href().map(|href| href.to_string()),
        children: match_children(&entry, list)?,
    })
}

fn without_ruby_annotations(title: Node<'_, '_>) -> Option<String> {
    let mut text = String::new();
    let mut annotation_end = 0;
    for node in title.descendants().skip(1) {
        if node.range().start < annotation_end {
            continue;
        }
        if matches!(node.tag_name().name(), "rt" | "rp") {
            annotation_end = node.range().end;
        } else if node.is_text() {
            text.push_str(node.text().unwrap_or_default());
        } else if node.has_tag_name("img") {
            let alternative = node.attribute("alt").or_else(|| node.attribute("title"));
            text.push_str(alternative.unwrap_or_default());
        }
    }
    (annotation_end != 0).then(|| {
        let label = text
            .lines()
            .map(str::trim)
            .filter(|line| !line.is_empty())
            .collect::<Vec<_>>()
            .join(" ");
        if label.is_empty() {
            title
                .attribute("title")
                .unwrap_or_default()
                .trim()
                .to_owned()
        } else {
            label
        }
    })
}
