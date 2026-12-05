use super::parse_extracted_epub;
use std::fs;
use tempfile::TempDir;

#[test]
fn epub3_toc_keeps_nested_label_text_in_order_without_ruby_annotations() {
    let fixture = epub_fixture(Some(
        r#"<?xml version="1.0" encoding="UTF-8"?>
        <!-- Navigation document -->
        <!DOCTYPE html>
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:h="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
            <nav epub:type="toc"><ol>
                <li><a href="../chapter%20one.xhtml#start">第<span><ruby>一<h:rp>(</h:rp><h:rt><span>いち</span></h:rt><h:rp>)</h:rp></ruby></span>章 &amp; 序</a>
                    <ol><li><a href="../chapter%20one.xhtml#start"><span>同じ</span><ruby>頁<rt>ページ</rt></ruby></a></li></ol>
                </li>
                <li><span>別の<ruby>部<rt>ぶ</rt></ruby></span>
                    <ol><li><a href="../chapter%20one.xhtml#other">補足</a></li></ol>
                </li>
            </ol></nav>
            <nav epub:type="landmarks"><ol><li><a href="../chapter%20one.xhtml#start">Landmark</a></li></ol></nav>
        </body></html>"#,
    ));

    let book = parse_extracted_epub(fixture.path().to_str().unwrap().to_owned()).unwrap();
    let toc = book.toc();
    assert_eq!(toc.children.len(), 2);
    let chapter = &toc.children[0];
    assert_eq!(chapter.label, "第一章 & 序");
    assert_eq!(
        chapter.href.as_deref(),
        Some("/EPUB/chapter%20one.xhtml#start")
    );
    assert_eq!(chapter.children.len(), 1);
    assert_eq!(chapter.children[0].label, "同じ頁");
    assert_eq!(chapter.children[0].href, chapter.href);

    let group = &toc.children[1];
    assert_eq!(group.label, "別の部");
    assert_eq!(group.href, None);
    assert_eq!(group.children.len(), 1);
    assert_eq!(group.children[0].label, "補足");
    assert_eq!(
        group.children[0].href.as_deref(),
        Some("/EPUB/chapter%20one.xhtml#other")
    );
}

#[test]
fn toc_uses_rbook_ncx_fallback_when_epub3_nav_is_absent() {
    let fixture = epub_fixture(None);
    let book = parse_extracted_epub(fixture.path().to_str().unwrap().to_owned()).unwrap();

    let toc = book.toc();
    assert_eq!(toc.children.len(), 1);
    assert_eq!(toc.children[0].label, "Legacy");
    assert_eq!(
        toc.children[0].href.as_deref(),
        Some("/EPUB/chapter%20one.xhtml#start")
    );
}

#[test]
fn toc_preserves_rbook_entries_when_nav_xhtml_cannot_be_matched() {
    let fixture = epub_fixture(Some(
        r#"<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
            <nav epub:type="toc"><ol><li>
                <a href="../chapter%20one.xhtml#start">序</a>
                <a href="../chapter%20one.xhtml#other"><ruby>章<rt>しょう</rt></ruby></a>
            </li></ol></nav>
        </body></html>"#,
    ));
    let book = parse_extracted_epub(fixture.path().to_str().unwrap().to_owned()).unwrap();

    let toc = book.toc();
    assert_eq!(toc.children.len(), 1);
    assert_eq!(toc.children[0].label, "章しょう");
    assert_eq!(
        toc.children[0].href.as_deref(),
        Some("/EPUB/chapter%20one.xhtml#other")
    );
}

#[test]
fn toc_does_not_expand_xhtml_entity_declarations() {
    let fixture = epub_fixture(Some(
        r#"<!DOCTYPE html [<!ENTITY custom "Expansion">]>
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
            <nav epub:type="toc"><ol><li>
                <a href="../chapter%20one.xhtml"><ruby>章<rt>しょう</rt></ruby> &custom;</a>
            </li></ol></nav>
        </body></html>"#,
    ));
    let book = parse_extracted_epub(fixture.path().to_str().unwrap().to_owned()).unwrap();

    assert_eq!(book.toc().children[0].label, "章しょう &custom;");
}

#[test]
fn toc_keeps_text_alternatives_when_ruby_has_no_base_text() {
    let fixture = epub_fixture(Some(
        r#"<!DOCTYPE html []>
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
            <nav epub:type="toc"><ol>
                <li><a href="../chapter%20one.xhtml#start"><ruby><img src="icon.png" alt="章"/><rt>しょう</rt></ruby></a></li>
                <li><a href="../chapter%20one.xhtml#other" title="補足"><ruby><img src="icon.png" alt=""/><rt>ほそく</rt></ruby></a></li>
            </ol></nav>
        </body></html>"#,
    ));
    let book = parse_extracted_epub(fixture.path().to_str().unwrap().to_owned()).unwrap();

    assert_eq!(book.toc().children[0].label, "章");
    assert_eq!(book.toc().children[1].label, "補足");
}

fn epub_fixture(nav: Option<&str>) -> TempDir {
    let root = tempfile::tempdir().unwrap();
    let path = root.path();
    fs::create_dir_all(path.join("META-INF")).unwrap();
    fs::create_dir_all(path.join("EPUB/nav")).unwrap();
    fs::write(
        path.join("META-INF/container.xml"),
        r#"<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">
            <rootfiles><rootfile full-path="EPUB/book.opf" media-type="application/oebps-package+xml"/></rootfiles>
        </container>"#,
    )
    .unwrap();
    let nav_item = match nav {
        Some(nav) => {
            fs::write(path.join("EPUB/nav/contents.xhtml"), nav).unwrap();
            r#"<item id="nav" href="nav/contents.xhtml" media-type="application/xhtml+xml" properties="nav"/>"#
        }
        None => "",
    };
    fs::write(
        path.join("EPUB/book.opf"),
        format!(r#"<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book-id">
            <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:identifier id="book-id">test</dc:identifier><dc:title>Test book</dc:title><dc:language>ja</dc:language>
            </metadata>
            <manifest>
                <item id="chapter" href="chapter%20one.xhtml" media-type="application/xhtml+xml"/>
                {nav_item}
                <item id="ncx" href="legacy.ncx" media-type="application/x-dtbncx+xml"/>
            </manifest>
            <spine toc="ncx"><itemref idref="chapter"/></spine>
        </package>"#),
    )
    .unwrap();
    fs::write(
        path.join("EPUB/chapter one.xhtml"),
        r#"<html xmlns="http://www.w3.org/1999/xhtml"><body><p id="start">始め</p><p id="other">会話</p></body></html>"#,
    )
    .unwrap();
    fs::write(
        path.join("EPUB/legacy.ncx"),
        r#"<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><navMap>
            <navPoint id="legacy"><navLabel><text>Legacy</text></navLabel><content src="chapter%20one.xhtml#start"/></navPoint>
        </navMap></ncx>"#,
    )
    .unwrap();
    root
}
