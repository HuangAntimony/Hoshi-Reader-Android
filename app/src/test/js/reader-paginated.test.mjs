import assert from 'node:assert/strict';
import fs from 'node:fs';
import { webcrypto } from 'node:crypto';
import test from 'node:test';
import vm from 'node:vm';
import { TextRangeFixture } from './dom-range-fixture.mjs';

const readerPaginatedUrl = new URL('../../main/assets/hoshi-web/reader/reader-paginated.js', import.meta.url);
const readerContinuousUrl = new URL('../../main/assets/hoshi-web/reader/reader-continuous.js', import.meta.url);
const readerViewportUrl = new URL('../../main/assets/hoshi-web/reader/reader-viewport.js', import.meta.url);
const readerSasayakiUrl = new URL('../../main/assets/hoshi-web/reader/reader-sasayaki.js', import.meta.url);
const readerTextSemanticsUrl = new URL('../../main/assets/hoshi-web/reader/reader-text-semantics.js', import.meta.url);
const readerDomTextUrl = new URL('../../main/assets/hoshi-web/reader/reader-dom-text.js', import.meta.url);
const readerMediaSemanticsUrl = new URL('../../main/assets/hoshi-web/reader/reader-media-semantics.js', import.meta.url);

function readerTextSemanticsSource() {
    return fs.readFileSync(readerTextSemanticsUrl, 'utf8');
}

function readerDomTextSource() {
    return fs.readFileSync(readerDomTextUrl, 'utf8');
}

function readerMediaSemanticsSource() {
    return fs.readFileSync(readerMediaSemanticsUrl, 'utf8');
}

function readerSource(url, options = {}) {
    const readerSasayaki = fs.readFileSync(readerSasayakiUrl, 'utf8');
    return fs.readFileSync(url, 'utf8')
        .replace('__HOSHI_READER_PARAGRAPH_SCRIPT__', fs.readFileSync(new URL('../../main/assets/hoshi-web/reader/reader-paragraph.js', import.meta.url), 'utf8'))
        .replaceAll('__HOSHI_PARAGRAPH_ENABLED__', String(options.paragraphMode ?? false))
        .replaceAll('__HOSHI_PARAGRAPH_TEXT_ANIMATION__', 'false')
        .replaceAll('__HOSHI_PARAGRAPH_TEXT_SPEED__', '35')
        .replaceAll('__HOSHI_PARAGRAPH_MAX_SENTENCES__', '0')
        .replaceAll('__HOSHI_PARAGRAPH_SPLIT_DIALOGUE__', 'false')
        .replace('__HOSHI_HIGHLIGHTS_SCRIPT__', options.highlightsScript ?? '')
        .replace('__HOSHI_READER_VIEWPORT_SCRIPT__', fs.readFileSync(readerViewportUrl, 'utf8'))
        .replace('__HOSHI_READER_SASAYAKI_SCRIPT__', readerSasayaki)
        .replace('__HOSHI_READER_TEXT_SEMANTICS_SCRIPT__', options.textSemanticsScript ?? readerTextSemanticsSource())
        .replace('__HOSHI_READER_DOM_TEXT_SCRIPT__', options.domTextScript ?? readerDomTextSource())
        .replace('__HOSHI_READER_MEDIA_SEMANTICS_SCRIPT__', options.mediaSemanticsScript ?? readerMediaSemanticsSource())
        .replaceAll('__HOSHI_INITIAL_CHAPTER_INDEX__', String(options.initialChapterIndex ?? 0))
        .replaceAll('__HOSHI_RESTORE_TOKEN_LITERAL__', JSON.stringify('restore-token'))
        .replaceAll('__HOSHI_CONFIGURE_CONTINUOUS_VIEWPORT__',
            `window.hoshiReader.configureViewport(${options.horizontalPaddingRatio ?? 0}, ${options.verticalPaddingRatio ?? 0}, 0, 0, 1, 0, 1)`)
        .replaceAll('__HOSHI_VERTICAL_PADDING_BLOCK_RATIO__', '0')
        .replaceAll('__HOSHI_VERTICAL_PADDING_GAP_RATIO__', '0')
        .replaceAll('__HOSHI_IMAGE_WIDTH_VIEWPORT_RATIO__', '1')
        .replaceAll('__HOSHI_IMAGE_HEIGHT_VIEWPORT_RATIO__', '1')
        .replaceAll('__HOSHI_IMAGE_WIDTH_REDUCTION_PX__', '0')
        .replaceAll('__HOSHI_BLUR_IMAGES__', 'false')
        .replaceAll('__HOSHI_TRAILING_SPACER_HEIGHT_LITERAL__', JSON.stringify('0px'))
        .replaceAll('__HOSHI_TRAILING_SPACER_WIDTH_LITERAL__', JSON.stringify('0px'))
        .replaceAll('__HOSHI_INITIAL_HIGHLIGHTS__',
            options.initialHighlights ? `function() { ${options.initialHighlights} }` : 'null')
        .replaceAll('__HOSHI_RESTORE_SCRIPTS__', options.restoreScripts ?? '');
}

function testStyle() {
    const values = new Map();
    return {
        setProperty(name, value) {
            values.set(name, value);
        },
        getPropertyValue(name) {
            return values.get(name) ?? '';
        },
    };
}

class TestNode {
    constructor(nodeType) {
        this.nodeType = nodeType;
        this.parentNode = null;
    }

    get parentElement() {
        return this.parentNode?.nodeType === 1 ? this.parentNode : null;
    }

    get previousSibling() {
        if (!this.parentNode) return null;
        const index = this.parentNode.childNodes.indexOf(this);
        return index > 0 ? this.parentNode.childNodes[index - 1] : null;
    }

    get nextSibling() {
        if (!this.parentNode) return null;
        const index = this.parentNode.childNodes.indexOf(this);
        return index >= 0 && index + 1 < this.parentNode.childNodes.length
            ? this.parentNode.childNodes[index + 1]
            : null;
    }

    get firstChild() {
        return this.childNodes?.[0] ?? null;
    }

    replaceWith(node) {
        if (!this.parentNode) return;
        const parent = this.parentNode;
        const index = parent.childNodes.indexOf(this);
        if (index < 0) return;
        parent.childNodes.splice(index, 1);
        this.parentNode = null;
        const replacements = node.nodeType === 11 ? [...node.childNodes] : [node];
        replacements.forEach((child, offset) => {
            child.parentNode = parent;
            parent.childNodes.splice(index + offset, 0, child);
        });
        if (node.nodeType === 11) node.childNodes = [];
    }
}

class TestText extends TestNode {
    constructor(value) {
        super(3);
        this.nodeValue = value;
    }

    get textContent() {
        return this.nodeValue;
    }

    set textContent(value) {
        this.nodeValue = value;
    }
}

class TestElement extends TestNode {
    constructor(tagName) {
        super(1);
        this.tagName = tagName.toUpperCase();
        this.childNodes = [];
        this.className = '';
        this.dataset = {};
        this.style = testStyle();
        this.classList = {
            add: (...names) => {
                const classes = new Set(this.className.split(/\s+/).filter(Boolean));
                names.forEach((name) => classes.add(name));
                this.className = [...classes].join(' ');
            },
            remove: (...names) => {
                const remove = new Set(names);
                this.className = this.className
                    .split(/\s+/)
                    .filter((name) => name && !remove.has(name))
                    .join(' ');
            },
            contains: (name) => {
                return this.className.split(/\s+/).includes(name);
            },
        };
    }

    appendChild(child) {
        if (child.nodeType === 11) {
            [...child.childNodes].forEach((fragmentChild) => this.appendChild(fragmentChild));
            child.childNodes = [];
            return child;
        }
        child.parentNode?.removeChild(child);
        child.parentNode = this;
        this.childNodes.push(child);
        return child;
    }

    insertBefore(child, before) {
        child.parentNode?.removeChild(child);
        child.parentNode = this;
        const index = before ? this.childNodes.indexOf(before) : -1;
        if (index < 0) {
            this.childNodes.push(child);
        } else {
            this.childNodes.splice(index, 0, child);
        }
        return child;
    }

    removeChild(child) {
        const index = this.childNodes.indexOf(child);
        if (index >= 0) {
            this.childNodes.splice(index, 1);
            child.parentNode = null;
        }
        return child;
    }

    remove() {
        this.parentNode?.removeChild(this);
    }

    addEventListener(name, callback) {
        this.listeners ??= new Map();
        this.listeners.set(name, callback);
    }

    scrollTo(options) {
        if (Number.isFinite(options.left)) this.scrollLeft = options.left;
        if (Number.isFinite(options.top)) this.scrollTop = options.top;
    }

    scrollBy(options) {
        this.scrollTo({ left: this.scrollLeft + (options.left || 0), top: this.scrollTop + (options.top || 0) });
    }

    scrollIntoView(options) {
        this.scrollIntoViewCalls = this.scrollIntoViewCalls ?? [];
        this.scrollIntoViewCalls.push(options ?? {});
    }

    getAttribute() {
        return null;
    }

    setAttribute() {}

    normalize() {
        const normalized = [];
        this.childNodes.forEach((child) => {
            if (child.nodeType === 1) child.normalize();
            const previous = normalized[normalized.length - 1];
            if (child.nodeType === 3 && previous?.nodeType === 3) {
                previous.nodeValue += child.nodeValue;
                child.parentNode = null;
            } else {
                normalized.push(child);
            }
        });
        this.childNodes = normalized;
    }

    matches(selector) {
        return selector.split(',').some((item) => item.trim().toUpperCase() === this.tagName);
    }

    closest(selector) {
        const selectors = selector.split(',').map((item) => item.trim().toUpperCase());
        let node = this;
        while (node) {
            if (selector === '[data-hoshi-chapter]' && node.dataset?.hoshiChapter !== undefined) return node;
            if (node.nodeType === 1 && selectors.includes(node.tagName)) return node;
            node = node.parentNode;
        }
        return null;
    }

    querySelectorAll(selector) {
        if (selector === 'ruby') return queryRuby(this);
        const tagSelector = queryTagSelectorList(selector);
        if (tagSelector) return queryByTags(this, tagSelector);
        return [];
    }

    getClientRects() {
        return [this.getBoundingClientRect()];
    }

    getBoundingClientRect() {
        return this.rect ?? { left: 0, right: 0, top: 0, bottom: 0, width: 0, height: 0 };
    }

    get textContent() {
        return this.childNodes.map((child) => child.textContent).join('');
    }
}

class TestFragment extends TestNode {
    constructor() {
        super(11);
        this.childNodes = [];
    }

    appendChild(child) {
        child.parentNode = this;
        this.childNodes.push(child);
        return child;
    }

    removeChild(child) {
        const index = this.childNodes.indexOf(child);
        if (index >= 0) {
            this.childNodes.splice(index, 1);
            child.parentNode = null;
        }
        return child;
    }
}

class TestRange extends TextRangeFixture {
    constructor() {
        super();
        this.node = null;
        this.startNode = null;
        this.startOffset = 0;
        this.endNode = null;
        this.endOffset = 0;
        this.insertionParent = null;
        this.insertionIndex = null;
    }

    get startContainer() { return this.startNode; }
    get endContainer() { return this.endNode; }
    get collapsed() { return this.startNode === this.endNode && this.startOffset === this.endOffset; }

    cloneRange() {
        const range = new TestRange();
        range.setStart(this.startNode, this.startOffset);
        range.setEnd(this.endNode, this.endOffset);
        return range;
    }

    selectNodeContents(node) {
        this.node = node;
        this.startNode = node;
        this.startOffset = 0;
        this.endNode = node;
        this.endOffset = node.textContent?.length ?? 0;
    }

    setStart(node, offset = 0) {
        this.node = node;
        this.startNode = node;
        this.startOffset = offset;
    }

    setEnd(node, offset = node.textContent?.length ?? 0) {
        this.endNode = node;
        this.endOffset = offset;
    }

    extractContents() {
        const fragment = new TestFragment();
        if (this.startNode !== this.endNode || this.startNode?.nodeType !== 3) return fragment;
        const textNode = this.startNode;
        const parent = textNode.parentNode;
        if (!parent) return fragment;
        const index = parent.childNodes.indexOf(textNode);
        if (index < 0) return fragment;
        const value = textNode.nodeValue;
        const before = value.slice(0, this.startOffset);
        const selected = value.slice(this.startOffset, this.endOffset);
        const after = value.slice(this.endOffset);
        // DOM Range extraction retains the original start text node. Earlier
        // cue ranges can still reference its prefix when wrapping in reverse.
        textNode.nodeValue = before;
        const replacements = [textNode];
        if (after) replacements.push(new TestText(after));
        replacements.forEach((node) => {
            node.parentNode = parent;
        });
        parent.childNodes.splice(index, 1, ...replacements);
        this.insertionParent = parent;
        this.insertionIndex = index + 1;
        if (selected) fragment.appendChild(new TestText(selected));
        return fragment;
    }

    insertNode(node) {
        if (this.insertionParent && this.insertionIndex !== null) {
            node.parentNode?.removeChild(node);
            node.parentNode = this.insertionParent;
            this.insertionParent.childNodes.splice(this.insertionIndex, 0, node);
            this.insertionIndex += 1;
            return;
        }
        if (this.startNode?.nodeType !== 3) return;
        const textNode = this.startNode;
        const parent = textNode.parentNode;
        if (!parent) return;
        const index = parent.childNodes.indexOf(textNode);
        if (index < 0) return;
        const value = textNode.nodeValue;
        const before = value.slice(0, this.startOffset);
        const after = value.slice(this.startOffset);
        const replacements = [];
        if (before) replacements.push(new TestText(before));
        replacements.push(node);
        if (after) replacements.push(new TestText(after));
        replacements.forEach((replacement) => {
            replacement.parentNode = parent;
        });
        parent.childNodes.splice(index, 1, ...replacements);
        textNode.parentNode = null;
    }

    getClientRects() {
        if (this.node?.rangeRects) return this.node.rangeRects(this.startOffset, this.endOffset);
        return this.node?.rects ?? [];
    }

    getBoundingClientRect() {
        const rects = this.getClientRects();
        if (!rects.length) {
            return { left: 0, right: 0, top: 0, bottom: 0, width: 0, height: 0 };
        }
        const left = Math.min(...rects.map((rect) => rect.left));
        const right = Math.max(...rects.map((rect) => rect.right));
        const top = Math.min(...rects.map((rect) => rect.top));
        const bottom = Math.max(...rects.map((rect) => rect.bottom));
        return { left, right, top, bottom, width: right - left, height: bottom - top };
    }

    detach() {}
}

function testRect(top, bottom, left = 0, right = 20) {
    return { left, right, top, bottom, width: right - left, height: bottom - top };
}

function queryRuby(root) {
    const result = [];
    const visit = (node) => {
        if (node.nodeType === 1 && node.tagName === 'RUBY') result.push(node);
        if (node.childNodes) node.childNodes.forEach(visit);
    };
    visit(root);
    return result;
}

function queryByTag(root, tagName) {
    return queryByTags(root, [tagName]);
}

function queryByTags(root, tagNames) {
    const result = [];
    const normalizedTags = new Set(tagNames.map((tagName) => tagName.toUpperCase()));
    const visit = (node) => {
        if (node.nodeType === 1 && normalizedTags.has(node.tagName)) result.push(node);
        if (node.childNodes) node.childNodes.forEach(visit);
    };
    visit(root);
    return result;
}

function queryTagSelectorList(selector) {
    const tags = selector.split(',').map((item) => item.trim()).filter(Boolean);
    if (!tags.length) return null;
    return tags.every((tag) => /^[a-z]+$/i.test(tag)) ? tags : null;
}

function loadReader(body, sourceUrl = readerPaginatedUrl, options = {}) {
    if (sourceUrl === readerContinuousUrl) {
        if (body.tagName !== 'BODY') {
            const content = body;
            body = new TestElement('body');
            body.appendChild(content);
        }
        if (!body.childNodes.some(node => node.dataset?.hoshiChapter !== undefined)) {
            const section = new TestElement('section');
            section.dataset.hoshiChapter = '0';
            for (const child of [...body.childNodes]) section.appendChild(child);
            body.appendChild(section);
        }
    }
    body.scrollLeft ??= 0;
    body.scrollTop ??= 0;
    body.clientWidth ??= 480;
    body.clientHeight ??= 800;
    body.rect ??= testRect(0, 800, 0, 480);
    const head = new TestElement('head');
    const documentElement = new TestElement('html');
    documentElement.appendChild(head);
    documentElement.appendChild(body);
    const documentHead = Object.hasOwn(options, 'documentHead') ? options.documentHead : head;
    const document = {
        body,
        baseURI: 'https://appassets.androidplatform.net/epub/Text/chapter.xhtml',
        head: documentHead,
        documentElement,
        fonts: { ready: options.fontsReady ?? Promise.resolve() },
        readyState: 'loading',
        createDocumentFragment() {
            return new TestFragment();
        },
        createTextNode(text) {
            return new TestText(text);
        },
        createElement(tagName) {
            return new TestElement(tagName);
        },
        createRange() {
            return new TestRange();
        },
        createTreeWalker(root, whatToShow, filter) {
            const nodes = [];
            const visit = (node) => {
                if (node.nodeType === 3 && (!filter || filter.acceptNode(node) === 1)) nodes.push(node);
                node.childNodes?.forEach(visit);
            };
            visit(root);
            let index = -1;
            return {
                get currentNode() { return nodes[index] ?? root; },
                set currentNode(node) { index = nodes.indexOf(node); },
                nextNode() { return nodes[++index] ?? null; },
            };
        },
        querySelector(selector) {
            if (selector === 'img') return this.querySelectorAll(selector)[0] ?? null;
            if (selector !== 'meta[name="viewport"]') return null;
            return head.childNodes.find((node) => node.tagName === 'META' && node.name === 'viewport') ?? null;
        },
        querySelectorAll(selector) {
            if (selector === 'body > [data-hoshi-chapter]') return body.childNodes.filter(node => node.dataset?.hoshiChapter !== undefined);
            if (selector === 'ruby') return queryRuby(body);
            const tagSelector = queryTagSelectorList(selector);
            if (tagSelector) return queryByTags(body, tagSelector);
            return [];
        },
        getElementsByTagName(tagName) {
            return tagName.toLowerCase() === 'head' ? [head] : [];
        },
        addEventListener(event, listener) { options.documentEvents?.set(event, listener); },
    };
    const window = {
        addEventListener(event, listener) { options.windowEvents?.set(event, listener); },
        navigator: { userAgent: options.userAgent },
        innerHeight: 800,
        innerWidth: 480,
        scrollX: 0,
        scrollY: 0,
        scrollTo(leftOrOptions, top) {
            if (typeof leftOrOptions === 'object') {
                if (Number.isFinite(leftOrOptions.left)) this.scrollX = leftOrOptions.left;
                if (Number.isFinite(leftOrOptions.top)) this.scrollY = leftOrOptions.top;
                return;
            }
            if (Number.isFinite(leftOrOptions)) this.scrollX = leftOrOptions;
            if (Number.isFinite(top)) this.scrollY = top;
        },
        scrollBy(delta) {
            if (Number.isFinite(delta?.left)) this.scrollX += delta.left;
            if (Number.isFinite(delta?.top)) this.scrollY += delta.top;
        },
        getComputedStyle() {
            return { writingMode: options.writingMode ?? 'vertical-rl', getPropertyValue: () => '' };
        },
    };
    if (options.restoreMessages) {
        window.HoshiReaderRestore = {
            postMessage(message) {
                options.restoreMessages.push(message);
            },
        };
    }
    document.scrollingElement = documentElement;
    const css = options.css ?? { highlights: { delete() {}, set() {} } };
    vm.runInNewContext(readerSource(sourceUrl, options), {
        CSS: css,
        crypto: webcrypto,
        Highlight: class extends Set { constructor(...ranges) { super(ranges); } },
        URL,
        document,
        performance: { now: options.now ?? (() => 0) },
        Node: { ELEMENT_NODE: 1, TEXT_NODE: 3 },
        NodeFilter: { SHOW_TEXT: 4, FILTER_ACCEPT: 1, FILTER_REJECT: 2 },
        setTimeout: options.setTimeout ?? function(callback) {
            callback();
            return 0;
        },
        clearTimeout: options.clearTimeout ?? function() {},
        requestAnimationFrame: options.requestAnimationFrame ?? function(callback) {
            callback();
            return 0;
        },
        cancelAnimationFrame() {},
        window,
    });
    const reader = window.hoshiReader;
    if (sourceUrl === readerContinuousUrl) {
        // Unit tests also exercise reader methods independently of asynchronous initialization.
        reader.chapters = document.querySelectorAll('body > [data-hoshi-chapter]');
    }
    return { reader, document, head, window };
}

function rubyParagraph() {
    const paragraph = new TestElement('p');
    const ruby = new TestElement('ruby');
    ruby.appendChild(new TestText('歩'));
    const rt = new TestElement('rt');
    rt.appendChild(new TestText('あゆむ'));
    ruby.appendChild(rt);

    paragraph.appendChild(new TestText('進藤'));
    paragraph.appendChild(ruby);
    paragraph.appendChild(new TestText('。'));
    paragraph.appendChild(new TestText('そ'));
    paragraph.appendChild(new TestText('れ'));
    return { paragraph, ruby };
}

for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
    test(`${sourceUrl.pathname.split('/').pop()} counts Korean and skips ruby fallback in offsets and cues`, () => {
        const body = new TestElement('body');
        const intro = body.appendChild(new TestText('𠮟가、'));
        const ruby = new TestElement('ruby');
        const base = new TestText('한글');
        ruby.appendChild(base);
        for (const [tag, text] of [['rp', 'fallback'], ['rt', 'reading'], ['rp', '주석']]) {
            const annotation = new TestElement(tag);
            annotation.appendChild(new TestText(text));
            ruby.appendChild(annotation);
        }
        body.appendChild(ruby);
        const tail = new TestText(' ㄱㆎA');
        body.appendChild(tail);
        const { reader } = loadReader(body, sourceUrl);
        reader.buildNodeOffsets();

        assert.equal(reader.nodeStartOffsets.get(base), 2);
        assert.equal(reader.nodeStartRawOffsets.get(base), 3);
        assert.equal(reader.nodeStartOffsets.get(tail), 4);
        assert.equal(reader.nodeStartRawOffsets.get(tail), 5);
        assert.equal(reader.textOffsetForCharCount(intro, 1), 2);

        reader.isEInkMode = () => false;
        reader.applySasayakiCues([{ id: 'korean', start: 2, length: 2 }]);
        assert.equal(reader.cueWrappers.get('korean').map((wrapper) => wrapper.textContent).join(''), '한글');
    });
}

function rubyParagraphWithWhitespaceTextNodes() {
    const { paragraph, ruby } = rubyParagraph();
    ruby.insertBefore(new TestText('\n  '), ruby.firstChild);
    ruby.appendChild(new TestText(' \n'));
    return { paragraph, ruby };
}

for (const method of ['buildNodeOffsets', 'buildPaginationMetrics']) {
    test(`paginated ${method} scans ruby text without native walker filter callbacks`, () => {
        const body = new TestElement('body');
        body.appendChild(new TestText('𠮟가、'));
        const ruby = new TestElement('ruby');
        const base = new TestText('한글');
        ruby.appendChild(base);
        const annotations = [];
        for (const tag of ['rt', 'rp']) {
            const annotation = new TestElement(tag);
            const nested = new TestElement('span');
            const text = new TestText('reading');
            nested.appendChild(text);
            annotation.appendChild(nested);
            ruby.appendChild(annotation);
            annotations.push(text);
        }
        body.appendChild(ruby);
        const tail = new TestText(' ㄱㆎA');
        body.appendChild(tail);
        const { reader, document } = loadReader(body);
        reader.pageHeight = 800;
        reader.pageWidth = 480;
        let filterCalls = 0;
        const createTreeWalker = document.createTreeWalker;
        document.createTreeWalker = (root, whatToShow, filter) => createTreeWalker(root, whatToShow,
            filter && { acceptNode(node) { filterCalls += 1; return filter.acceptNode(node); } });

        const metrics = reader[method]();

        if (method === 'buildNodeOffsets') {
            assert.equal(reader.nodeStartOffsets.get(base), 2);
            assert.equal(reader.nodeStartRawOffsets.get(base), 3);
            assert.equal(reader.nodeStartOffsets.get(tail), 4);
            assert.equal(reader.nodeStartRawOffsets.get(tail), 5);
            for (const annotation of annotations) {
                assert.equal(reader.nodeStartOffsets.has(annotation), false);
                assert.equal(reader.nodeStartRawOffsets.has(annotation), false);
            }
        } else {
            assert.equal(metrics.totalChars, 7);
        }
        assert.equal(filterCalls, 0, 'whole-chapter scans must avoid per-node native-to-JS filter calls');
    });
}

for (const vertical of [true, false]) {
    test(`paginated metrics reuse text rectangles with vertical=${vertical}`, () => {
        const body = new TestElement('body');
        for (const text of ['前', '隠', '後']) body.appendChild(new TestText(text));
        const { reader, document } = loadReader(body);
        reader.getScrollContext = () => ({ vertical, pageSize: 800, maxScroll: 3200 });
        reader.getPagePosition = () => 100;
        const rects = [
            [testRect(10, 30, 10, 30), testRect(810, 830, 810, 830)],
            [],
            [testRect(1610, 1630, 1610, 1630)],
        ];
        const reads = [0, 0, 0];
        let fallbackReads = 0;
        document.createRange = () => {
            let index, end;
            return {
                selectNodeContents(node) { index = end = body.childNodes.indexOf(node); },
                setStart(node) { index = body.childNodes.indexOf(node); },
                setEnd(node) { end = body.childNodes.indexOf(node); },
                getClientRects() {
                    if (index !== end) return rects.slice(index, end + 1).flat();
                    reads[index] += 1; return rects[index];
                },
                getBoundingClientRect() {
                    assert.equal(index, 1, 'bounding fallback is only needed for an empty rect list');
                    fallbackReads += 1;
                    return testRect(0, 0, 0, 0);
                },
            };
        };

        const metrics = reader.buildPaginationMetrics();

        assert.equal(metrics.minScroll, 0);
        assert.equal(metrics.maxScroll, 1600);
        assert.equal(metrics.totalChars, 3);
        assert.deepEqual(Array.from(metrics.textRanges, ({ node, first, start, end, count }) =>
            [body.childNodes.indexOf(node), first, start, end, count]), [
            [0, 110, 110, 930, 1], [1, 100, Infinity, Infinity, 1], [2, 1710, 1710, 1730, 1],
        ]);
        assert.deepEqual(reads, [1, 1, 1]);
        assert.equal(fallbackReads, 1);
    });
}

for (const vertical of [true, false]) {
    test(`page progress and reveal reuse layout measurements with vertical=${vertical}`, () => {
        const body = new TestElement('body');
        const highlights = new Map();
        const { reader, window } = loadReader(body, readerPaginatedUrl, {
            css: { highlights }, requestAnimationFrame: () => 1,
        });
        let scroll = 0;
        let measurements = 0;
        reader.getScrollContext = () => ({ vertical, pageSize: 800, maxScroll: 159200 });
        reader.getPagePosition = () => scroll;
        const pages = [];
        for (let page = 0; page < 200; page++) {
            const wrapper = new TestElement('span');
            wrapper.className = 'hoshi-sasayaki-cue';
            const text = new TestText('甲𠮷。');
            const punctuation = new TestText('！？');
            for (const node of [text, punctuation]) {
                Object.defineProperty(node, 'rects', { get() {
                    measurements++;
                    const position = page * 800 + (page % 2 ? 0 : 20) - scroll;
                    return [testRect(position, position + 40, position, position + 40)];
                } });
                wrapper.appendChild(node);
            }
            const rt = new TestElement('rt');
            rt.appendChild(new TestText('こうよし'));
            wrapper.appendChild(rt);
            body.appendChild(wrapper);
            pages.push({ text, punctuation });
        }
        reader.buildPaginationMetrics();
        measurements = 0;

        for (const page of [0, 199, 1, 100]) {
            // WebView can round the painted page origin past the first glyph.
            scroll = page * 800 + (page % 2 ? 0.125 : 0);
            assert.equal(reader.calculateProgress(), page / 200);
            window.hoshiParagraph.animateText(35);
            const range = [...highlights.get('hoshi-animation')][0];
            assert.equal(range.startContainer, pages[page].text);
            assert.equal(range.startOffset, 1);
            assert.equal(range.endContainer, pages[page].punctuation, 'punctuation-only nodes still animate');
        }
        assert.equal(measurements, 0, 'turns must not remeasure the chapter after layout');

        const replacement = new TestText('新しい本文');
        replacement.rects = [testRect(20, 60, 20, 60)];
        for (const child of [...body.childNodes]) body.removeChild(child);
        body.appendChild(replacement);
        reader.buildNodeOffsets();
        assert.equal(reader.calculateProgress(), 0, 'DOM changes invalidate layout measurements');
        window.hoshiParagraph.animateText(35);
        assert.equal([...highlights.get('hoshi-animation')][0].endContainer, replacement);
    });

    test(`progress still measures text straddling the viewport with vertical=${vertical}`, () => {
        const body = new TestElement('body');
        const { reader } = loadReader(body);
        let scroll = 0;
        reader.getScrollContext = () => ({ vertical, pageSize: 800, maxScroll: 1600 });
        reader.getPagePosition = () => scroll;
        const before = new TestText('前');
        const after = new TestText('後');
        const crossing = new TestText('甲𠮷乙');
        let outsideReads = 0;
        for (const [node, position] of [[before, 20], [after, 1000]]) {
            Object.defineProperty(node, 'rects', { get() {
                outsideReads++;
                return [testRect(position - scroll, position + 20 - scroll, position - scroll, position + 20 - scroll)];
            } });
            body.appendChild(node);
        }
        // DOM order need not match geometric order; both sides must be counted.
        body.appendChild(crossing);
        crossing.rangeRects = (start, end) => [[0, 740], [1, 780], [3, 840]]
            .filter(([offset]) => offset >= start && offset < end)
            .map(([, position]) => testRect(position - scroll, position + 20 - scroll, position - scroll, position + 20 - scroll));
        reader.buildPaginationMetrics();
        outsideReads = 0;
        scroll = 800;

        assert.equal(reader.calculateProgress(), 3 / 5);
        reader.assignPagePosition = (_, position) => { scroll = position; };
        assert.equal(reader.previewPageTurn('backward'), 'preview');
        assert.equal(scroll, 0);
        assert.equal(reader.calculateProgress(), 3 / 5, 'crossing text counts from the committed viewport');
        reader.cancelPageTurn();
        assert.equal(scroll, 800);
        assert.equal(outsideReads, 0, 'only crossing text needs character geometry');
    });
}

function imgAt(top, bottom, left = 0, right = 20) {
    const img = new TestElement('img');
    img.rect = testRect(top, bottom, left, right);
    return img;
}

function textRunAfter(node) {
    const values = [];
    let next = node.nextSibling;
    while (next?.nodeType === 3) {
        values.push(next.nodeValue);
        next = next.nextSibling;
    }
    return values;
}

function assertRubyTextNodesAreNormalized(sourceUrl) {
    const { paragraph, ruby } = rubyParagraphWithWhitespaceTextNodes();
    const { reader } = loadReader(paragraph, sourceUrl);

    assert.equal(typeof reader.normalizeReaderText, 'function');
    reader.normalizeReaderText(paragraph);

    assert.deepEqual(
        ruby.childNodes.map((node) => node.nodeType === 3 ? `text:${node.nodeValue}` : node.tagName),
        ['SPAN', 'RT'],
    );
    assert.equal(ruby.childNodes[0].textContent, '歩');
    assert.equal(ruby.textContent, '歩あゆむ');
}

for (const [mode, sourceUrl] of [['paginated', readerPaginatedUrl], ['continuous', readerContinuousUrl]]) {
    for (const [engine, expected] of [
        ['Chrome/157.0.8103.50', ['。', 'そ', 'れ']],
        ['Chrome/158.0.0.0', ['。それ']],
        ['Chrome/160.0.0.0', ['。それ']],
        ['unknown engine', ['。', 'そ', 'れ']],
    ]) {
        test(`${mode} applies the vertical ruby workaround for ${engine} as needed`, () => {
            const { paragraph, ruby } = rubyParagraph();
            paragraph.normalize();
            const { reader } = loadReader(paragraph, sourceUrl, { userAgent: engine });

            reader.normalizeReaderText(paragraph);

            assert.deepEqual(textRunAfter(ruby), expected);
            assert.deepEqual(ruby.childNodes.map(node => node.tagName), ['SPAN', 'RT']);
        });
    }
}

test('paginated reader re-stabilizes ruby-adjacent text after unwrap normalizes siblings', () => {
    const { paragraph, ruby } = rubyParagraph();
    const wrapper = new TestElement('span');
    wrapper.appendChild(new TestText('追加'));
    paragraph.appendChild(wrapper);
    const { reader } = loadReader(paragraph);

    reader.unwrap([wrapper]);

    assert.deepEqual(textRunAfter(ruby).slice(0, 4), ['。', 'そ', 'れ', '追']);
});

test('paginated reader-specific text normalization keeps ruby-adjacent text stable', () => {
    const { paragraph, ruby } = rubyParagraph();
    paragraph.normalize();
    const { reader } = loadReader(paragraph);

    assert.equal(typeof reader.normalizeReaderText, 'function');
    reader.normalizeReaderText(paragraph);

    assert.deepEqual(textRunAfter(ruby).slice(0, 3), ['。', 'そ', 'れ']);
});

test('paginated reader removes ruby whitespace text nodes and wraps base text nodes', () => {
    assertRubyTextNodesAreNormalized(readerPaginatedUrl);
});

test('paged and continuous readers use shared text semantics', () => {
    [readerPaginatedUrl, readerContinuousUrl].forEach((sourceUrl) => {
        const body = new TestElement('body');
        body.appendChild(new TestText('本文。'));
        const { reader, window } = loadReader(body, sourceUrl);
        const originalCountChars = window.hoshiReaderTextSemantics.countChars;
        let countCalls = 0;
        window.hoshiReaderTextSemantics.countChars = (text) => {
            countCalls += 1;
            return originalCountChars(text);
        };

        assert.equal(reader.countChars('一、二'), 2);
        assert.equal(countCalls, 1);
    });
});

test('paged and continuous readers use shared DOM text normalization', () => {
    [readerPaginatedUrl, readerContinuousUrl].forEach((sourceUrl) => {
        const body = new TestElement('body');
        const { paragraph, ruby } = rubyParagraphWithWhitespaceTextNodes();
        body.appendChild(paragraph);

        const { reader, window } = loadReader(body, sourceUrl);
        reader.isVertical = () => true;
        const originalNormalizeReaderText = window.hoshiReaderDomText.normalizeReaderText;
        let normalizeCalls = 0;
        window.hoshiReaderDomText.normalizeReaderText = (context, parent) => {
            normalizeCalls += 1;
            return originalNormalizeReaderText(context, parent);
        };

        reader.normalizeReaderText(paragraph);

        assert.equal(normalizeCalls, 1);
        assert.equal(paragraph.textContent, '進藤歩あゆむ。それ');
        assert.ok(textRunAfter(ruby).includes('。'));
    });
});

test('paged and continuous readers use shared media setup', () => {
    [readerPaginatedUrl, readerContinuousUrl].forEach((sourceUrl) => {
        const body = new TestElement('body');
        const mediaSemanticsScript = `
          window.__mediaSetupCalls = [];
          window.hoshiReaderMediaSemantics = {
            loadImageReferenceCounts: function() { return Promise.resolve(); },
            setupReaderImages: function(scope, options) {
              window.__mediaSetupCalls.push({
                documentScope: scope === document,
                blurImages: options.blurImages,
                hasImageBridge: options.imageBridge === window.HoshiReaderImage,
                liveBlur: !!options.liveBlur,
                waitForImages: options.waitForImages
              });
              return Promise.resolve();
            }
          };
        `;
        const { reader, window } = loadReader(body, sourceUrl, { mediaSemanticsScript });
        window.HoshiReaderImage = { postMessage() {} };

        reader.initialize();

        assert.equal(window.__mediaSetupCalls.length, 1);
        assert.equal(window.__mediaSetupCalls[0].documentScope, true);
        assert.equal(window.__mediaSetupCalls[0].blurImages, false);
        assert.equal(window.__mediaSetupCalls[0].hasImageBridge, true);
        assert.equal(window.__mediaSetupCalls[0].waitForImages, sourceUrl === readerPaginatedUrl);
        assert.equal(window.__mediaSetupCalls[0].liveBlur, sourceUrl === readerContinuousUrl);
    });
});

test('paged and continuous readers use actual viewport height', () => {
    const paginatedBody = new TestElement('body');
    const paginated = loadReader(paginatedBody, readerPaginatedUrl);
    paginated.reader.initialize();

    assert.equal(paginated.document.documentElement.style.getPropertyValue('--page-height'), '800px');
    assert.equal(paginated.document.documentElement.style.getPropertyValue('--hoshi-reader-visible-height'), '800px');

    const continuousBody = new TestElement('body');
    const continuous = loadReader(continuousBody, readerContinuousUrl);
    continuous.reader.initialize();

    assert.equal(continuous.document.documentElement.style.getPropertyValue('--hoshi-continuous-height'), '800px');
    assert.equal(continuous.document.documentElement.style.getPropertyValue('--hoshi-reader-visible-height'), '800px');
    assert.equal(continuous.document.documentElement.style.getPropertyValue('--page-height'), '800px');
});

test('continuous viewport sets its insets and illustration bounds without laying out book text', () => {
    const { reader, window, document } = loadReader(new TestElement('body'), readerContinuousUrl);
    window.innerWidth = 400;
    window.innerHeight = 800;
    reader.contentViewport = () => assert.fail('viewport setup must not measure the book');
    reader.configureViewport(0.1, 0.125, 0.05, 0.1, 0.75, 1, 0.5);
    const value = key => document.documentElement.style.getPropertyValue('--hoshi-' + key);
    assert.equal(value('continuous-left'), '40px');
    assert.equal(value('continuous-top'), '100px');
    assert.equal(value('reader-visible-height'), '600px');
    assert.equal(value('image-max-width'), '239px');
    assert.equal(value('image-max-height'), '300px');
});

test('paginated restoreProgress at chapter start avoids eager pagination metrics', async () => {
    const body = new TestElement('body');
    const { reader } = loadReader(body);
    const scrolls = [];
    let builtMetrics = 0;
    let restored = 0;

    reader.getScrollContext = () => ({
        vertical: true,
        scrollEl: body,
        pageSize: 800,
        maxScroll: 4000,
    });
    reader.setPagePosition = (_context, position) => {
        scrolls.push(position);
        return position;
    };
    reader.registerSnapScroll = () => {};
    reader.refreshSasayakiCuePresentation = () => {};
    reader.notifyRestoreComplete = () => {
        restored += 1;
    };
    reader.buildPaginationMetrics = () => {
        builtMetrics += 1;
        return { minScroll: 800, maxScroll: 3200, totalChars: 1, textRanges: [] };
    };

    await reader.restoreProgress(0);

    assert.deepEqual(scrolls, [0]);
    assert.equal(restored, 1);
    assert.equal(builtMetrics, 0);
});

test('paginated initialization waits for fonts and images before indexing and restoring', async () => {
    for (const paragraphMode of [false, true]) for (const fontsFirst of [false, true]) {
        const body = new TestElement('body');
        const { paragraph, ruby } = rubyParagraph();
        body.appendChild(paragraph);
        const events = [];
        let resolveFonts;
        const fontsReady = new Promise((resolve) => {
            resolveFonts = resolve;
        });
        const mediaSemanticsScript = `
          window.hoshiReaderMediaSemantics = {
            loadImageReferenceCounts: function() {
              window.__events.push('references');
              return new Promise(function(resolve) { window.__resolveReferences = resolve; });
            },
            setupReaderImages: function() {
              window.__events.push('setup');
              return new Promise(function(resolve) {
                window.__resolveImages = resolve;
              });
            }
          };
        `;
        const restoreScripts = "window.__events.push('restore'); window.hoshiReader.restoreProgress(0);";
        const { reader, window, document } = loadReader(body, readerPaginatedUrl, {
            mediaSemanticsScript,
            fontsReady,
            paragraphMode,
            restoreScripts,
            restoreMessages: [],
        });
        window.__events = events;
        window.hoshiReaderDocumentPreparation = { resume() {
            assert.equal(ruby.firstChild.tagName, 'SPAN', 'ruby prepared before first layout');
            events.push('resume');
        } };
        Object.defineProperty(document.fonts, 'ready', { get() {
            assert.ok(events.includes('resume'), 'font readiness is read after restoring display');
            return fontsReady;
        } });
        if (paragraphMode) {
            window.hoshiParagraph.layoutParagraphs = () => events.push('paragraph');
            window.hoshiParagraph.fragmentBlocks = () => events.push('fragments');
        }
        const buildOffsets = reader.buildNodeOffsets.bind(reader);
        reader.buildNodeOffsets = () => {
            buildOffsets();
            events.push('offsets');
        };

        reader.initialize();
        reader.initialize();
        await Promise.resolve();

        const prepared = ['references', 'setup', ...(paragraphMode ? ['paragraph'] : []), 'resume'];
        assert.deepEqual(events, prepared);

        if (fontsFirst) resolveFonts();
        else window.__resolveImages();
        for (let i = 0; i < 3; i += 1) {
            await Promise.resolve();
        }
        assert.deepEqual(events, prepared);

        if (fontsFirst) window.__resolveImages();
        else resolveFonts();
        for (let i = 0; i < 10; i += 1) {
            await Promise.resolve();
        }

        const measured = [...prepared, ...(paragraphMode ? ['fragments'] : []), 'offsets'];
        assert.deepEqual(events, measured, 'slow image counts must not block layout/indexing');
        window.__resolveReferences();
        for (let i = 0; i < 10; i += 1) await Promise.resolve();
        assert.deepEqual(events, [...measured, 'restore'], 'counts must be ready before restore/media holds');
    }
});

test('continuous initialization restores while later chapters still contain unloaded images', async () => {
    const body = new TestElement('body');
    const opening = body.appendChild(new TestElement('section'));
    opening.dataset.hoshiChapter = '0';
    const text = opening.appendChild(new TestText('本文'));
    const later = body.appendChild(new TestElement('section'));
    later.dataset.hoshiChapter = '1';
    const image = later.appendChild(new TestElement('img'));
    image.complete = false;
    let fontsLoaded;
    const restoreMessages = [];
    const { reader } = loadReader(body, readerContinuousUrl, {
        fontsReady: new Promise(resolve => { fontsLoaded = resolve; }),
        restoreScripts: 'window.hoshiReader.restoreProgress(0);',
        restoreMessages,
        setTimeout() { assert.fail('continuous restore must not wait for an image layout timer'); },
    });

    reader.initialize();
    await Promise.resolve();
    assert.deepEqual(restoreMessages, []);
    assert.equal(typeof image.onload, 'function');
    fontsLoaded();
    await new Promise(resolve => setImmediate(resolve));

    assert.deepEqual(restoreMessages, ['restore-token']);
    assert.equal(reader.nodeStartOffsets.get(text), 0);
    assert.equal(image.complete, false);
});

test('measurement initializes without fetching playback image-reference counts', async () => {
    const { reader, window } = loadReader(new TestElement('body'), readerPaginatedUrl, {
        mediaSemanticsScript: `window.hoshiReaderMediaSemantics = {
            loadImageReferenceCounts() { throw new Error('playback references must not be fetched by measurement'); },
            setupReaderImages() { return Promise.resolve(); }
        };`,
        restoreScripts: 'window.__measured = true;',
    });
    window.hoshiReaderMeasurement = true;
    reader.measurementYield = () => Promise.resolve();
    reader.initialize();
    for (let i = 0; i < 20; i++) await Promise.resolve();
    assert.equal(window.__measured, true);
});

for (const measurement of [true, false]) {
    test(`image chapters wait for resources without an extra timer (measurement=${measurement})`, async () => {
        const body = new TestElement('body');
        body.appendChild(new TestElement('img'));
        const timers = [];
        const { reader, window, document } = loadReader(body, readerPaginatedUrl, {
            mediaSemanticsScript: `window.hoshiReaderMediaSemantics = {
                loadImageReferenceCounts() { return Promise.resolve(); },
                setupReaderImages() { return new Promise(resolve => window.__imagesReady = resolve); }
            };`,
            setTimeout: (callback, delay) => timers.push({ callback, delay }),
            restoreScripts: 'window.__measured = true;',
        });
        let fontsReady;
        document.fonts.ready = new Promise(resolve => { fontsReady = resolve; });
        window.hoshiReaderMeasurement = measurement;
        reader.measurementYield = () => Promise.resolve();
        reader.initialize();
        for (let i = 0; i < 20; i++) await Promise.resolve();
        assert.equal(window.__measured, undefined);
        window.__imagesReady();
        for (let i = 0; i < 20; i++) await Promise.resolve();
        assert.equal(window.__measured, undefined, 'font readiness still gates geometry');
        fontsReady();
        for (let i = 0; i < 20; i++) await Promise.resolve();
        assert.deepEqual(timers, [], 'resource completion must not add a fixed delay');
        assert.equal(window.__measured, true);
    });
}

for (const [firstText, secondText] of [['一二', '三四五'], ['가힣', 'ㄱㆎ한'], ['一𠮟', '三𠮟五']]) {
    test(`paginated restoreProgress lands on the page containing ${secondText}`, async () => {
        const body = new TestElement('body');
        body.scrollTop = 0;
        body.scrollHeight = 3_200;
        const first = new TestText(firstText);
        first.rects = [testRect(0, 40)];
        const punctuation = new TestText('。');
        punctuation.rects = [testRect(780, 800)];
        const second = new TestText(secondText);
        second.rects = [testRect(1_620, 1_660)];
        body.appendChild(first);
        body.appendChild(punctuation);
        body.appendChild(second);
        const restoreMessages = [];
        const { reader } = loadReader(body, readerPaginatedUrl, { restoreMessages });
        reader.pageHeight = 800;
        reader.pageWidth = 480;
        reader.registerSnapScroll = (position) => {
            reader.snapPosition = position;
        };
        reader.refreshSasayakiCuePresentation = () => {};
        reader.buildNodeOffsets();
        reader.createWalker = () => { throw new Error('restore must reuse the text index'); };
        reader.countChars = () => { throw new Error('restore must not recount the chapter'); };

        await reader.restoreProgress(0.6);
        for (let i = 0; i < 5; i += 1) {
            await Promise.resolve();
        }

        assert.equal(body.scrollTop, 1_600);
        assert.equal(reader.snapPosition, 1_600);
        assert.deepEqual(restoreMessages, ['restore-token']);
    });
}

test('continuous Korean restore lands inside the target text after a supplementary character', async () => {
    const body = new TestElement('body');
    const first = new TestElement('p');
    first.appendChild(new TestText('𠮟가'));
    const second = new TestElement('p');
    second.appendChild(new TestText('ㄱㆎ한'));
    body.appendChild(first);
    body.appendChild(second);
    const { reader, window } = loadReader(body, readerContinuousUrl, { writingMode: 'horizontal-tb' });
    second.firstChild.rangeRects = (start, end) => {
        assert.equal(start, 1);
        assert.equal(end, 2);
        return [testRect(120, 147)];
    };

    await reader.restoreProgress(0.6);

    assert.equal(body.scrollTop, 120);
    assert.equal(window.scrollY, 0);
    assert.equal(second.textContent, 'ㄱㆎ한');
});

for (const vertical of [true, false]) {
    test(`continuous progress ignores a clipped sliver of the preceding ${vertical ? 'column' : 'line'}`, () => {
        const body = new TestElement('body');
        const text = new TestText('前後');
        body.appendChild(text);
        text.rangeRects = (start, end) => {
            const rects = vertical
                ? [testRect(0, 20, 479, 499), testRect(0, 20, 450, 470)]
                : [testRect(-19, 1), testRect(10, 30)];
            return rects.slice(start, end);
        };
        const { reader } = loadReader(body, readerContinuousUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
        });

        assert.equal(reader.calculateProgress(), 0.5);
    });

    test(`continuous progress skips every text run on a clipped preceding ${vertical ? 'column' : 'line'}`, () => {
        const body = new TestElement('body');
        for (const [i, word] of ['読書', 'の', '時間', '次'].entries()) {
            const text = new TestText(word);
            text.rects = [vertical
                ? (i < 3 ? testRect(0, 20, 479, 499) : testRect(0, 20, 450, 470))
                : (i < 3 ? testRect(-19, 1) : testRect(10, 30))];
            body.appendChild(text);
        }
        const { reader } = loadReader(body, readerContinuousUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
        });
        assert.equal(reader.calculateProgress(), 5 / 6);
    });

    test(`continuous restore aligns the actual ${vertical ? 'column' : 'line'} without splitting text nodes`, async () => {
        const body = new TestElement('body');
        const text = new TestText('前𠮟가後');
        body.appendChild(text);
        const restoreMessages = [];
        const { reader, window } = loadReader(body, readerContinuousUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
            restoreMessages,
        });
        body.scrollLeft = vertical ? -800 : 0;
        body.scrollTop = vertical ? 0 : 800;
        text.rangeRects = (start, end) => {
            assert.equal(start, 1);
            assert.equal(end, 3);
            return [vertical ? testRect(50, 77, 100, 139) : testRect(120, 159)];
        };

        await reader.restoreProgress(0.25);

        assert.equal(body.scrollLeft, vertical ? -1141 : 0);
        assert.equal(body.scrollTop, vertical ? 0 : 920);
        assert.equal(window.scrollX, 0);
        assert.equal(window.scrollY, 0);
        assert.equal(reader.chapterRoot().firstChild, text);
        assert.equal(text.textContent, '前𠮟가後');
        assert.deepEqual(restoreMessages, ['restore-token']);
    });

    test(`continuous restore includes ruby elsewhere in the same ${vertical ? 'column' : 'line'}`, async () => {
        const body = new TestElement('body');
        const text = new TestText('前𠮟가後');
        body.appendChild(text);
        for (const [baseText, reading, baseRect, annotationRect] of [
            ['字', 'じ', vertical ? testRect(80, 107, 100, 139) : testRect(120, 159, 40, 60),
                vertical ? testRect(80, 107, 130, 150) : testRect(110, 130, 40, 60)],
            ['次', 'つぎ', vertical ? testRect(80, 107, 200, 239) : testRect(220, 259, 40, 60),
                vertical ? testRect(80, 107, 230, 250) : testRect(210, 230, 40, 60)],
            ['語', 'ご', vertical ? testRect(120, 147, 100, 139) : testRect(120, 159, 80, 100),
                vertical ? testRect(120, 147, 155, 175) : testRect(85, 105, 80, 100)],
            ['重', 'かさね', vertical ? testRect(120, 147, 135, 174) : testRect(155, 194, 80, 100),
                vertical ? testRect(120, 147, 190, 210) : testRect(30, 50, 80, 100)],
        ]) {
            const ruby = new TestElement('ruby');
            const base = new TestText(baseText);
            base.rects = [baseRect];
            ruby.appendChild(base);
            const rt = new TestElement('rt');
            const annotation = new TestText(reading);
            annotation.rects = [annotationRect];
            rt.appendChild(annotation);
            ruby.appendChild(rt);
            body.appendChild(ruby);
        }
        const { reader, window } = loadReader(body, readerContinuousUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
        });
        text.rangeRects = () => [vertical ? testRect(50, 77, 100, 139) : testRect(120, 159)];

        await reader.restoreProgress(1 / 8);

        assert.equal(body.scrollLeft, vertical ? -305 : 0);
        assert.equal(body.scrollTop, vertical ? 0 : 85);
    });
}

test('continuous restoreProgress zero aligns the chapter start and resets outer WebView scrolling', async () => {
    const body = new TestElement('body');
    body.scrollTop = 11;
    body.scrollLeft = -22;
    const restoreMessages = [];
    const { reader, document, window } = loadReader(body, readerContinuousUrl, {
        restoreMessages,
        writingMode: 'horizontal-tb',
    });
    window.scrollX = 33;
    window.scrollY = 44;
    document.documentElement.scrollTop = 55;
    document.documentElement.scrollLeft = 66;

    await reader.restoreProgress(0);
    for (let i = 0; i < 5; i += 1) {
        await Promise.resolve();
    }

    assert.equal(window.scrollX, 0);
    assert.equal(window.scrollY, 0);
    assert.equal(document.documentElement.scrollTop, 0);
    assert.equal(document.documentElement.scrollLeft, 0);
    const [alignment] = reader.chapterRoot().scrollIntoViewCalls;
    assert.deepEqual({ ...alignment }, { block: 'start', inline: 'nearest', behavior: 'instant' });
    assert.deepEqual(restoreMessages, ['restore-token']);
});

test('continuous restoreProgress one lands on the last text block end', async () => {
    const body = new TestElement('body');
    const first = new TestElement('p');
    first.appendChild(new TestText('前'));
    const last = new TestElement('p');
    last.appendChild(new TestText('終'));
    body.appendChild(first);
    body.appendChild(last);
    const restoreMessages = [];
    const { reader } = loadReader(body, readerContinuousUrl, {
        restoreMessages,
        writingMode: 'horizontal-tb',
    });

    await reader.restoreProgress(1);
    for (let i = 0; i < 5; i += 1) {
        await Promise.resolve();
    }

    assert.equal(last.scrollIntoViewCalls.length, 1);
    assert.equal(last.scrollIntoViewCalls[0].block, 'end');
    assert.equal(last.scrollIntoViewCalls[0].inline, 'nearest');
    assert.equal(last.scrollIntoViewCalls[0].behavior, 'instant');
    assert.equal(first.scrollIntoViewCalls, undefined);
    assert.deepEqual(restoreMessages, ['restore-token']);
});

for (const [beforeText, visibleText] of [['古都', '３年生'], ['가힣', 'ㄱㆎ한']]) {
    test(`paged and continuous progress counts ${beforeText} before the viewport`, () => {
        for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
            const body = new TestElement('body');
            const before = new TestText(beforeText);
            before.rects = [testRect(-60, -20)];
            const punctuation = new TestText('。');
            punctuation.rects = [testRect(20, 40)];
            const visible = new TestText(visibleText);
            visible.rects = [testRect(20, 40)];
            body.appendChild(before);
            body.appendChild(punctuation);
            body.appendChild(visible);
            const { reader, document } = loadReader(body, sourceUrl, {
                writingMode: sourceUrl === readerContinuousUrl ? 'horizontal-tb' : 'vertical-rl',
            });
            reader.pageHeight = 800;
            reader.pageWidth = 480;
            document.documentElement.scrollTop = 0;

            assert.equal(reader.calculateProgress(), 2 / 5);
        }
    });
}

test('paginated content metrics stop on a whole page despite trailing text overflow', () => {
    const body = new TestElement('body');
    body.scrollTop = 0;
    body.scrollHeight = 4250;
    const intro = new TestText('始');
    intro.rects = [testRect(0, 40)];
    const tail = new TestText('終');
    tail.rects = [testRect(4000, 4100)];
    body.appendChild(intro);
    body.appendChild(tail);
    const { reader } = loadReader(body);
    reader.pageHeight = 800;
    reader.pageWidth = 480;

    const metrics = reader.buildPaginationMetrics();

    assert.equal(metrics.maxScroll, 3200);
});

test('paginated forward navigation stops at the last whole page', () => {
    const body = new TestElement('body');
    body.scrollTop = 3200;
    body.scrollHeight = 4250;
    const tail = new TestText('終');
    tail.rects = [testRect(800, 900)];
    body.appendChild(tail);
    const { reader } = loadReader(body);
    reader.pageHeight = 800;
    reader.refreshSasayakiCuePresentation = () => {};

    assert.equal(reader.paginate('forward'), 'limit');
    assert.equal(body.scrollTop, 3200);
});

for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
    test(`native page turn returns progress in the same call (${sourceUrl.pathname.split('/').pop()})`, () => {
        const body = new TestElement('body');
        body.scrollTop = 0;
        for (const [text, top] of [['甲乙', 40], ['丙丁', 840]]) {
            const node = new TestText(text);
            Object.defineProperty(node, 'rects', { get: () => [testRect(top - body.scrollTop, top + 40 - body.scrollTop)] });
            body.appendChild(node);
        }
        body.scrollBy = delta => { body.scrollTop = Math.max(0, Math.min(800, body.scrollTop + delta.top)); };
        const { reader } = loadReader(body, sourceUrl, { writingMode: 'horizontal-tb' });
        reader.getScrollContext = () => ({ vertical: true, scrollEl: body, pageSize: 800, maxScroll: 800 });
        if (sourceUrl === readerPaginatedUrl) reader.buildPaginationMetrics();
        reader.refreshSasayakiCuePresentation = () => {};

        assert.equal(reader.paginateWithProgress('forward'), 0.5);
        assert.equal(body.scrollTop, 800);
        assert.equal(reader.paginateWithProgress('backward'), 0);
        assert.equal(body.scrollTop, 0);
        reader.calculateProgress = () => assert.fail('rejected navigation must not scan progress');
        assert.equal(reader.paginateWithProgress('backward'), 'limit');
        if (sourceUrl === readerPaginatedUrl) {
            reader.nativeSelectionActive = true;
            assert.equal(reader.paginateWithProgress('forward'), 'blocked');
        }
    });
}

test('preview progress is reusable only for the same measurements and position', () => {
    const body = new TestElement('body');
    const { reader } = loadReader(body);
    body.scrollTop = 0;
    reader.getScrollContext = () => ({ vertical: true, scrollEl: body, pageSize: 800, maxScroll: 1600 });
    reader.refreshSasayakiCuePresentation = () => {};
    reader.paginationMetrics = {
        minScroll: 0, maxScroll: 1600, totalChars: 3,
        textRanges: [0, 800, 1600].map(start => ({ start, end: start + 40, count: 1 })),
    };
    let scans = 0;
    const scan = reader.progressAtScroll.bind(reader);
    reader.progressAtScroll = (...args) => { scans++; return scan(...args); };
    assert.deepEqual([...reader.previewPageWithPosition('forward')], [1, 1 / 3]);
    assert.equal(reader.commitPageTurn('forward'), 1 / 3);
    assert.equal(scans, 1);
    assert.deepEqual([...reader.previewPageWithPosition('forward')], [2, 2 / 3]);
    reader.paginationMetrics = { ...reader.paginationMetrics, totalChars: 4 };
    assert.equal(reader.commitPageTurn('forward'), 2 / 4);
    assert.equal(scans, 3);
    assert.deepEqual([...reader.previewPageWithPosition('backward')], [1, 1 / 4]);
    reader.assignPagePosition = () => { body.scrollTop = 0; };
    assert.equal(reader.commitPageTurn('backward'), 0);
    assert.equal(scans, 5);
});

test('restoring a long chapter searches counted offsets across punctuation', async () => {
    const body = new TestElement('body');
    body.scrollHeight = 3_200;
    for (let i = 0; i < 2048; ++i) {
        const text = new TestText(i % 2 ? '。' : '𠮷');
        text.rects = [testRect(i < 1024 ? 20 : 820, i < 1024 ? 40 : 840)];
        body.appendChild(text);
    }
    const { reader } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildNodeOffsets();
    reader.refreshSasayakiCuePresentation = () => {};
    reader.notifyRestoreComplete = () => {};
    let reads = 0;
    reader.indexedTextNodes = new Proxy(reader.indexedTextNodes, {
        get(nodes, key) {
            if (key !== 'length') reads++;
            return nodes[key];
        },
    });
    await reader.restoreProgress(.5);
    assert.equal(body.scrollTop, 800);
    assert.ok(reads <= 14, 'restoring a position must not traverse all text nodes');
});

for (const vertical of [true, false]) {
    test(`page preview is reversible and reports a single committed page (vertical=${vertical})`, () => {
        const body = new TestElement('body');
        const axis = vertical ? 'scrollTop' : 'scrollLeft';
        body[axis] = 0;
        const { reader, window } = loadReader(body);
        const context = { vertical, scrollEl: body, pageSize: 800, maxScroll: 1600 };
        reader.getScrollContext = () => context;
        reader.paginationMetrics = { minScroll: 0, maxScroll: 0 };
        assert.equal(reader.previewPageTurn('forward'), 'limit');
        assert.equal(reader.previewPageTurn('backward'), 'limit');
        reader.paginationMetrics = {
            minScroll: 0, maxScroll: 1600, totalChars: 3,
            textRanges: [0, 800, 1600].map(start => ({ start, end: start + 40, count: 1 })),
        };
        const pages = [];
        window.lastPageScroll = 0;
        window.hoshiReaderPageReporting = true;
        window.HoshiReaderPage = { postMessage: (token, page) => pages.push(page) };
        reader.refreshSasayakiCuePresentation = () => {};
        assert.equal(reader.previewPageTurn('backward'), 'limit');
        assert.deepEqual([...reader.previewPageWithPosition('forward')], [1, 1 / 3]);
        reader.handlePagedBodyScroll();
        assert.equal(body[axis], 800);
        assert.equal(window.lastPageScroll, 0);
        assert.equal(reader.calculateProgress(), 0);
        assert.equal(reader.currentPage(), 0);
        assert.equal(reader.previewPageTurn('forward'), 'blocked');
        assert.equal(reader.paginateWithProgress('forward'), 'blocked');
        reader.cancelPageTurn();
        assert.equal(body[axis], 0);
        assert.equal(reader.commitPageTurn('forward'), 'blocked');
        assert.deepEqual(pages, []);
        assert.equal(reader.previewPageTurn('forward'), 'preview');
        assert.equal(reader.commitPageTurn('forward'), 1 / 3);
        assert.equal(reader.commitPageTurn('forward'), 'blocked');
        assert.equal(window.lastPageScroll, 800);
        assert.deepEqual(pages, [1]);
        assert.equal(reader.previewPageTurn('backward'), 'preview');
        reader.setPagePosition(context, 1600);
        assert.equal(reader.commitPageTurn('backward'), 'blocked');
        reader.cancelPageTurn();
        assert.equal(body[axis], 1600);
        assert.equal(reader.previewPageTurn('forward'), 'limit');
        assert.equal(reader.previewPageTurn('backward'), 'preview');
        reader.setNativeSelectionActive(true);
        assert.equal(body[axis], 1600);
        assert.equal(reader.previewPageTurn('backward'), 'blocked');
        assert.deepEqual(pages, [1, 2]);
    });
}

test('paginated chapter-end restore lands on the last whole page', async () => {
    const body = new TestElement('body');
    body.scrollTop = 0;
    body.scrollHeight = 4250;
    const tail = new TestText('終');
    tail.rects = [testRect(4000, 4100)];
    body.appendChild(tail);
    const { reader } = loadReader(body);
    reader.pageHeight = 800;
    reader.refreshSasayakiCuePresentation = () => {};

    await reader.restoreProgress(1);
    assert.equal(body.scrollTop, 3200);
});

test('reader initialization completes when an image has already failed loading', async () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        const image = new TestElement('img');
        image.complete = true;
        image.naturalWidth = 0;
        image.naturalHeight = 0;
        body.appendChild(image);
        const { reader } = loadReader(body, sourceUrl);
        let offsetsBuilt = 0;
        reader.buildNodeOffsets = () => {
            offsetsBuilt += 1;
        };

        reader.initialize();
        for (let i = 0; i < 10; i += 1) {
            await Promise.resolve();
        }

        assert.equal(offsetsBuilt, 1);
    }
});

test('continuous reader stabilizes vertical ruby-adjacent text like paginated reader', () => {
    const { paragraph, ruby } = rubyParagraph();
    paragraph.normalize();
    const { reader } = loadReader(paragraph, readerContinuousUrl);

    assert.equal(typeof reader.stabilizeRubyAdjacentTextNodes, 'function');
    reader.stabilizeRubyAdjacentTextNodes();

    assert.deepEqual(textRunAfter(ruby).slice(0, 3), ['。', 'そ', 'れ']);
});

test('continuous reader-specific text normalization keeps ruby-adjacent text stable', () => {
    const { paragraph, ruby } = rubyParagraph();
    paragraph.normalize();
    const { reader } = loadReader(paragraph, readerContinuousUrl);

    assert.equal(typeof reader.normalizeReaderText, 'function');
    reader.normalizeReaderText(paragraph);

    assert.deepEqual(textRunAfter(ruby).slice(0, 3), ['。', 'そ', 'れ']);
});

test('continuous reader removes ruby whitespace text nodes and wraps base text nodes', () => {
    assertRubyTextNodesAreNormalized(readerContinuousUrl);
});

test('continuous reader re-stabilizes ruby-adjacent text after unwrap normalizes siblings', () => {
    const { paragraph, ruby } = rubyParagraph();
    const wrapper = new TestElement('span');
    wrapper.appendChild(new TestText('追加'));
    paragraph.appendChild(wrapper);
    const { reader } = loadReader(paragraph, readerContinuousUrl);

    reader.unwrap([wrapper]);

    assert.deepEqual(textRunAfter(ruby).slice(0, 4), ['。', 'そ', 'れ', '追']);
});

test('Sasayaki highlight applies active DOM state without CSS Highlight API', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('蒸し暑い'));
        let cssHighlightSetCount = 0;
        const css = {
            highlights: {
                delete() {},
                set() {
                    cssHighlightSetCount += 1;
                },
            },
        };
        const { reader } = loadReader(body, sourceUrl, { css });
        reader.isEInkMode = () => false;

        reader.applySasayakiCues([{ id: 'cue', start: 0, length: 4 }]);
        reader.highlightSasayakiCue('cue', false);

        const content = sourceUrl === readerContinuousUrl ? reader.chapterRoot() : body;
        const wrappers = content.childNodes.filter((node) => node.nodeType === 1);
        const wrapper = wrappers[0];
        assert.equal(wrappers.length, 1);
        assert.equal(wrapper.nodeType, 1);
        assert.equal(wrapper.classList.contains('hoshi-sasayaki-cue'), true);
        assert.equal(wrapper.classList.contains('hoshi-sasayaki-active'), true);
        assert.equal(wrapper.textContent, '蒸し暑い');
        assert.equal(cssHighlightSetCount, 0);
    }
});

test('paragraph following never installs a missing cue or changes the running animation', () => {
    const body = new TestElement('body');
    body.appendChild(new TestText('前半後半'));
    const { reader, window } = loadReader(body);
    reader.isEInkMode = () => false;
    reader.applySasayakiCues([{ id: 'first', start: 0, length: 2 }]);
    window.hoshiParagraph.enabled = true;
    window.hoshiParagraph.finishTextAnimation = () => { throw new Error('following ended animation'); };
    window.hoshiParagraph.animatePage = () => { throw new Error('following restarted animation'); };
    reader.collectSasayakiCueRanges = () => { throw new Error('following modified chapter cue targets'); };
    reader.highlightSasayakiCue('first', false);
    const missing = { id: 'late', start: 2, length: 2 };
    assert.equal(reader.sasayakiCueTargetScroll(missing), null);
    assert.equal(reader.highlightSasayakiCue(missing, true), null);
    assert.deepEqual([...reader.cueWrappers.keys()], ['first']);
});

test('ordinary pagination retains its text nodes and measurements while switching prepared TTS cues', () => {
    const body = new TestElement('body');
    body.appendChild(new TestText('前半後半'));
    const { reader } = loadReader(body, readerPaginatedUrl);
    const cues = [{ id: 'tts-0-0', start: 0, length: 2 }, { id: 'tts-0-2', start: 2, length: 2 }];
    reader.applySasayakiCues(cues);
    const metrics = reader.buildPaginationMetrics();
    const entries = reader.indexedTextNodes;

    for (const cue of cues) reader.highlightSasayakiCue(cue, false);

    assert.equal(reader.activeCueId, cues[1].id);
    assert.equal(reader.paginationMetrics, metrics);
    assert.equal(reader.indexedTextNodes, entries);
});

test('paragraph appearance refresh leaves cue installation to document setup', () => {
    const body = new TestElement('body');
    body.appendChild(new TestText('前半後半'));
    const { reader, window } = loadReader(body);
    window.hoshiParagraph.enabled = true;
    reader.isEInkMode = () => true;
    reader.applySasayakiCues([{ id: 'first', start: 0, length: 2 }, { id: 'last', start: 2, length: 2 }]);
    reader.isEInkMode = () => false;
    reader.prepareSasayakiInlineTargets = () => { throw new Error('appearance refresh rewrote chapter DOM'); };
    reader.refreshSasayakiCuePresentation();
    assert.equal(body.textContent, '前半後半');
    assert.equal(reader.cueWrappers.size, 0);
});

test('unmatched chapter cues do not repeatedly cancel paragraph animation on appearance refresh', () => {
    const body = new TestElement('body');
    body.appendChild(new TestText('本文'));
    const { reader, window } = loadReader(body);
    window.hoshiParagraph.enabled = true;
    reader.isEInkMode = () => false;
    reader.applySasayakiCues([{ id: 'unmatched', start: 100, length: 2 }]);
    window.hoshiParagraph.finishTextAnimation = () => { throw new Error('refresh ended animation'); };
    reader.refreshSasayakiCuePresentation();
    assert.equal(reader.cueWrappers.size, 0);
});

test('non e-ink Sasayaki chapter load keeps iOS-style wrappers without e-ink geometry', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('蒸し暑い'));
        const { reader } = loadReader(body, sourceUrl);
        reader.isEInkMode = () => false;

        reader.applySasayakiCues([{ id: 'cue', start: 0, length: 4 }]);

        const wrappers = reader.cueWrappers.get('cue') ?? [];
        assert.equal(wrappers.length, 1);
        assert.equal(wrappers[0].classList.contains('hoshi-sasayaki-cue'), true);
        assert.equal(wrappers[0].textContent, '蒸し暑い');
        assert.equal(reader.cueGeometryRanges.size, 0);
    }
});

test('chapter setup indexes text once after restoring saved and narration highlights', async () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('京都東京大阪'));
        const { reader, window } = loadReader(body, sourceUrl, {
            highlightsScript: fs.readFileSync(new URL('../../main/assets/hoshi-web/reader/highlights.js', import.meta.url), 'utf8'),
            initialHighlights: `
                const records = [
                    { id: 'saved-1', color: 'blue', offset: 0, text: '京都' },
                    { id: 'saved-2', color: 'blue', offset: 2, text: '東京' },
                ];
                window.hoshiHighlights.applyHighlights(${sourceUrl === readerContinuousUrl ? '{ 0: records }' : 'records'}, false);
                window.hoshiReader.applySasayakiCues([{ id: 'cue', start: 4, length: 2 }], false);
            `,
            restoreScripts: 'window.__restored = true;',
        });
        const build = reader.buildNodeOffsets.bind(reader);
        const counts = [];
        reader.buildNodeOffsets = () => {
            counts.push([window.hoshiHighlights.highlights.size, reader.cueWrappers.size]);
            build();
        };

        reader.initialize();
        for (let i = 0; i < 30; i++) await Promise.resolve();

        assert.equal(window.__restored, true);
        assert.deepEqual(counts, [[2, 1]]);
        assert.equal(reader.nodeStartOffsets.get(reader.cueWrappers.get('cue')[0].firstChild), 4);
    }
});

test('Sasayaki cue includes punctuation between text nodes inside the same cue', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('古都'));
        body.appendChild(new TestText('。'));
        body.appendChild(new TestText('３年生'));
        const { reader } = loadReader(body, sourceUrl);
        reader.isEInkMode = () => false;

        reader.applySasayakiCues([{ id: 'cue', start: 0, length: 5 }]);

        const wrappers = reader.cueWrappers.get('cue') ?? [];
        assert.equal(wrappers.map((wrapper) => wrapper.textContent).join(''), '古都。３年生');
    }
});

test('e-ink Sasayaki chapter load keeps geometry available for id-only highlights', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('蒸し暑い'));
        const { reader } = loadReader(body, sourceUrl);
        let overlayRendered = 0;
        reader.isEInkMode = () => true;
        reader.renderSasayakiOverlay = () => {
            overlayRendered += 1;
        };
        reader.buildNodeOffsets();
        const offsets = reader.nodeStartOffsets;

        reader.applySasayakiCues([{ id: 'cue', start: 0, length: 4 }]);
        const result = reader.highlightSasayakiCue('cue', false);

        assert.equal(result, null);
        assert.equal(reader.cueWrappers.size, 0);
        assert.equal(reader.nodeStartOffsets, offsets);
        assert.equal((reader.cueGeometryRanges.get('cue') ?? []).length, 1);
        assert.equal(reader.activeCueId, 'cue');
        assert.equal(overlayRendered, 2);
    }
});

test('paginated Sasayaki ignores subpixel rounding on the current page but reports a real page turn', () => {
    for (const vertical of [true, false]) for (const rounding of [-0.18, 0.18]) {
        const body = new TestElement('body');
        body.scrollHeight = body.scrollWidth = 20_000;
        body.scrollTop = body.scrollLeft = 6_312 + rounding;
        const target = new TestElement('span');
        target.rect = testRect(100, 120, 100, 120);
        body.appendChild(target);
        const { reader } = loadReader(body, readerPaginatedUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
        });
        reader.pageHeight = reader.pageWidth = 789;

        assert.equal(reader.scrollToRange(target), false);
        assert.equal(reader.getPagePosition(reader.getScrollContext()), 6_312 + rounding);

        target.rect = testRect(900, 920, 900, 920);
        assert.equal(reader.scrollToRange(target), true);
        assert.equal(reader.getPagePosition(reader.getScrollContext()), 7_101);
    }
});

test('paginated Sasayaki does not report a page turn when the target clamps to the last whole page', () => {
    const body = new TestElement('body');
    body.scrollHeight = 7_189;
    body.scrollWidth = 480;
    body.scrollTop = 6_312;
    const target = new TestElement('span');
    target.rect = testRect(900, 920);
    body.appendChild(target);
    const { reader } = loadReader(body, readerPaginatedUrl);
    reader.pageHeight = 789;

    assert.equal(reader.scrollToRange(target), false);
    assert.equal(body.scrollTop, 6_312);
});

test('paginated Sasayaki media stop plan lists every image page before target cue', () => {
    const body = new TestElement('body');
    body.scrollHeight = 4_000;
    body.scrollWidth = 480;
    body.scrollTop = 0;
    body.scrollLeft = 0;
    body.appendChild(new TestText('一'));
    body.appendChild(imgAt(900, 1_300));
    body.appendChild(imgAt(1_720, 2_100));
    const target = new TestText('二三');
    target.rects = [testRect(2_500, 2_530)];
    body.appendChild(target);
    const { reader } = loadReader(body, readerPaginatedUrl);
    reader.pageHeight = 800;

    const stops = reader.sasayakiMediaStopsBeforeCue({ id: 'cue', start: 1, length: 2 });

    assert.deepEqual(
        Array.from(stops, (stop) => stop.scroll),
        [800, 1_600],
    );
});

test('paginated Sasayaki media stop plan ignores wide inline gaiji', () => {
    const body = new TestElement('body');
    body.scrollHeight = 2_400;
    body.scrollWidth = 480;
    body.scrollTop = 0;
    body.scrollLeft = 0;
    body.appendChild(new TestText('一'));
    const gaijiWide = imgAt(900, 1_000);
    gaijiWide.classList.add('gaiji-wide');
    body.appendChild(gaijiWide);
    const target = new TestText('二三');
    target.rects = [testRect(1_700, 1_730)];
    body.appendChild(target);
    const { reader } = loadReader(body, readerPaginatedUrl);
    reader.pageHeight = 800;

    const stops = reader.sasayakiMediaStopsBeforeCue({ id: 'cue', start: 1, length: 2 });

    assert.deepEqual(Array.from(stops), []);
});

test('paginated Sasayaki media stop plan ignores every class token containing gaiji', () => {
    const body = new TestElement('body');
    body.scrollHeight = 2_400;
    body.scrollWidth = 480;
    body.scrollTop = 0;
    body.scrollLeft = 0;
    body.appendChild(new TestText('一'));
    const gaijiVariant = imgAt(900, 1_000);
    gaijiVariant.classList.add('publisher-GaIjI-tall');
    body.appendChild(gaijiVariant);
    const target = new TestText('二三');
    target.rects = [testRect(1_700, 1_730)];
    body.appendChild(target);
    const { reader } = loadReader(body, readerPaginatedUrl);
    reader.pageHeight = 800;

    const stops = reader.sasayakiMediaStopsBeforeCue({ id: 'cue', start: 1, length: 2 });

    assert.deepEqual(Array.from(stops), []);
});

test('paginated Sasayaki media stop plan includes the current image page before target cue', () => {
    const body = new TestElement('body');
    body.scrollHeight = 2_400;
    body.scrollWidth = 480;
    body.scrollTop = 0;
    body.scrollLeft = 0;
    body.appendChild(imgAt(120, 620));
    const target = new TestText('二三');
    target.rects = [testRect(900, 930)];
    body.appendChild(target);
    const { reader } = loadReader(body, readerPaginatedUrl);
    reader.pageHeight = 800;

    const stops = reader.sasayakiMediaStopsBeforeCue({ id: 'cue', start: 0, length: 2 });

    assert.deepEqual(
        Array.from(stops, (stop) => stop.scroll),
        [0],
    );
});

test('paginated Sasayaki media stop command moves to the image page and reports progress', () => {
    const body = new TestElement('body');
    body.scrollHeight = 2_400;
    body.scrollWidth = 480;
    body.scrollTop = 0;
    body.scrollLeft = 0;
    const first = new TestText('一');
    first.rects = [testRect(0, 20)];
    body.appendChild(first);
    body.appendChild(imgAt(900, 1_200));
    const second = new TestText('二');
    second.rects = [testRect(1_700, 1_720)];
    body.appendChild(second);
    const { reader } = loadReader(body, readerPaginatedUrl);
    reader.pageHeight = 800;

    const progress = reader.showSasayakiMediaStop({ scroll: 800 });

    assert.equal(body.scrollTop, 800);
    assert.equal(typeof progress, 'number');
});

test('continuous Sasayaki media stop plan uses scroll targets for the current image before cue', () => {
    const body = new TestElement('body');
    body.scrollHeight = 2_400;
    body.scrollWidth = 480;
    body.appendChild(imgAt(0, 500));
    const target = new TestText('二三');
    target.rects = [testRect(900, 930)];
    body.appendChild(target);
    const { reader, document } = loadReader(body, readerContinuousUrl, { writingMode: 'horizontal-tb' });
    document.documentElement.scrollTop = 0;

    reader.applySasayakiCues([{ id: 'cue', start: 0, length: 2 }]);
    reader.cueWrappers.get('cue')[0].rect = testRect(900, 930);
    const stops = reader.sasayakiMediaStopsBeforeCue({ id: 'cue', start: 0, length: 2 });

    assert.deepEqual(
        Array.from(stops, (stop) => stop.scroll),
        [0],
    );
    assert.equal(reader.showSasayakiMediaStop(stops[0]), reader.calculateProgress());
    assert.equal(document.documentElement.scrollTop, 0);
});

test('continuous Sasayaki media stop plan skips a visible image when the target cue is already visible', () => {
    const body = new TestElement('body');
    body.appendChild(imgAt(0, 800, 320, 480));
    body.appendChild(new TestText('二三'));
    const { reader, document } = loadReader(body, readerContinuousUrl, { writingMode: 'vertical-rl' });
    document.documentElement.scrollLeft = 0.35;

    reader.applySasayakiCues([{ id: 'cue', start: 0, length: 2 }]);
    reader.cueWrappers.get('cue')[0].rect = testRect(120, 150, 160, 190);
    const stops = reader.sasayakiMediaStopsBeforeCue({ id: 'cue', start: 0, length: 2 });

    assert.deepEqual(Array.from(stops), []);
});

test('paginated Sasayaki media stop chapter-end plan includes an image-only first page', () => {
    const body = new TestElement('body');
    body.scrollHeight = 800;
    body.scrollWidth = 480;
    body.scrollTop = 0;
    body.scrollLeft = 0;
    body.appendChild(imgAt(120, 620));
    const { reader } = loadReader(body, readerPaginatedUrl);
    reader.pageHeight = 800;

    const stops = reader.sasayakiMediaStopsToChapterEnd();

    assert.deepEqual(
        Array.from(stops, (stop) => stop.scroll),
        [0],
    );
});

test('active non e-ink Sasayaki cue can refresh into e-ink overlay', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('蒸し暑い'));
        const { reader } = loadReader(body, sourceUrl);
        let eInkMode = false;
        let overlayRendered = 0;
        reader.isEInkMode = () => eInkMode;
        reader.renderSasayakiOverlay = () => {
            overlayRendered += 1;
        };

        reader.applySasayakiCues([{ id: 'cue', start: 0, length: 4 }]);
        reader.highlightSasayakiCue('cue', false);
        eInkMode = true;
        reader.refreshSasayakiCuePresentation();

        assert.equal(reader.activeCueId, 'cue');
        assert.equal((reader.cueGeometryRanges.get('cue') ?? []).length, 1);
        assert.equal(overlayRendered, 1);
    }
});

test('reader initialization requires XHTML document.head like iOS', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        const { reader, document } = loadReader(body, sourceUrl, { documentHead: null });

        assert.equal(document.head, null);

        assert.throws(() => reader.initialize(), /appendChild/);
    }
});

test('Sasayaki assigns Japanese boundary punctuation identically for batch and single cues', () => {
    const cases = [
        ['「こんにちは。」', [5], ['「こんにちは。」']],
        ['「そうか。わかった。」', [3, 4], ['「そうか。', 'わかった。」']],
        ['そうか……わかった。', [3, 4], ['そうか……', 'わかった。']],
        ['「……本当！？」', [2], ['「……本当！？」']],
        ['彼は言った。「行こう」', [5, 3], ['彼は言った。', '「行こう」']],
        ['『「本当？」』', [2], ['『「本当？」』']],
        ['前文。　「次の文。」', [2, 3], ['前文。', '「次の文。」']],
        ['𠮟った――「え？」', [3, 1], ['𠮟った――', '「え？」']],
    ];
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        for (const [text, lengths, expected] of cases) {
            const body = new TestElement('body');
            // Every character lives in a separate inline node.
            for (const char of text) {
                const span = new TestElement('span');
                span.appendChild(new TestText(char));
                body.appendChild(span);
            }
            const { reader } = loadReader(body, sourceUrl);
            let start = 0;
            const cues = lengths.map((length, id) => {
                const cue = { id: String(id), start, length };
                start += length;
                return cue;
            });
            const texts = (results) => Array.from(results, ({ ranges }) =>
                ranges.map(({ node, start, end }) => node.textContent.slice(start, end)).join(''));
            assert.deepEqual(texts(reader.collectSasayakiCueRanges(cues)), expected, text);
            for (let i = 0; i < cues.length; i++) {
                assert.deepEqual(texts(reader.collectSasayakiCueRanges([cues[i]])), [expected[i]], text);
            }
        }
    }
});

test('Sasayaki boundary expansion stops at paragraphs, breaks, media, whitespace and unknown symbols', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        for (const barrier of ['p', 'br', 'img', ' ', '🙂', '.']) {
            const body = new TestElement('body');
            body.appendChild(new TestText('前'));
            if (barrier === 'p') {
                const paragraph = new TestElement('p');
                paragraph.appendChild(new TestText('……次。'));
                body.appendChild(paragraph);
            } else {
                body.appendChild(['br', 'img'].includes(barrier) ? new TestElement(barrier) : new TestText(barrier));
                body.appendChild(new TestText('……次。'));
            }
            const { reader } = loadReader(body, sourceUrl);
            const result = reader.collectSasayakiCueRanges([{ id: 'first', start: 0, length: 1 }, { id: 'next', start: 1, length: 1 }]);
            const texts = Array.from(result, ({ ranges }) => ranges.map(({ node, start, end }) => node.textContent.slice(start, end)).join(''));
            assert.deepEqual(texts, ['前', ['🙂', '.'].includes(barrier) ? '次。' : '……次。'], barrier);
            assert.equal(reader.collectSasayakiCueRanges([{ id: 'empty', start: 0, length: 0 }])[0].ranges.length, 0);
        }
    }
});

test('Sasayaki punctuation uses the same bounds in wrappers and e-ink geometry after reapplying cues', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        for (const eInk of [false, true]) {
            const body = new TestElement('body');
            body.appendChild(new TestText('「一。」『二！？』'));
            const { reader } = loadReader(body, sourceUrl);
            reader.isEInkMode = () => eInk;
            const cues = [{ id: 'a', start: 0, length: 1 }, { id: 'b', start: 1, length: 1 }];
            for (let iteration = 0; iteration < 2; iteration++) {
                reader.applySasayakiCues(cues);
                const texts = cues.map(({ id }) => eInk
                    ? Array.from(reader.cueGeometryRanges.get(id), (r) => r.startNode.textContent.slice(r.startOffset, r.endOffset)).join('')
                    : Array.from(reader.cueWrappers.get(id), (node) => node.textContent).join(''));
                assert.deepEqual(texts, ['「一。」', '『二！？』']);
            }
        }
    }
});

test('Sasayaki DOM punctuation indexing preserves the existing walker character offsets', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('一'));
        const script = new TestElement('script');
        script.appendChild(new TestText('ignored'));
        body.appendChild(script);
        const tail = body.appendChild(new TestText('「二。」'));
        const { reader } = loadReader(body, sourceUrl);
        reader.buildNodeOffsets();
        const cue = { id: 'cue', start: reader.nodeStartOffsets.get(tail), length: 1 };
        const [{ ranges }] = reader.collectSasayakiCueRanges([cue]);
        assert.equal(ranges.map(({ node, start, end }) => node.textContent.slice(start, end)).join(''), '「二。」');
    }
});

test('Sasayaki includes ruby base punctuation without reading annotation text or layout', () => {
    for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
        const body = new TestElement('body');
        body.appendChild(new TestText('「'));
        const ruby = new TestElement('ruby');
        ruby.appendChild(new TestText('𠮟'));
        const rt = new TestElement('rt');
        const styledAnnotation = new TestElement('div');
        styledAnnotation.appendChild(new TestText('しか'));
        rt.appendChild(styledAnnotation);
        ruby.appendChild(rt);
        body.appendChild(ruby);
        body.appendChild(new TestText('。」'));
        const { reader } = loadReader(body, sourceUrl);
        const [{ ranges }] = reader.collectSasayakiCueRanges([{ id: 'a', start: 0, length: 1 }]);
        assert.equal(ranges.map(({ node, start, end }) => node.textContent.slice(start, end)).join(''), '「𠮟。」');
    }
});


for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
    test(`${sourceUrl.pathname.split('/').pop()} highlights body text when a saved selection starts or ends inside ruby`, () => {
        for (const annotationAtStart of [true, false]) {
            const body = new TestElement('body');
            body.appendChild(new TestText('前'));
            const ruby = new TestElement('ruby');
            const first = new TestText('瑞');
            const rt = new TestElement('rt');
            const reading = new TestText('みず');
            rt.appendChild(reading);
            const second = new TestText('々');
            ruby.appendChild(first); ruby.appendChild(rt); ruby.appendChild(second);
            body.appendChild(ruby);
            const { reader, window, document } = loadReader(body, sourceUrl, {
                highlightsScript: fs.readFileSync(new URL('../../main/assets/hoshi-web/reader/highlights.js', import.meta.url), 'utf8'),
            });
            reader.buildNodeOffsets();
            const range = document.createRange();
            range.setStart(annotationAtStart ? reading : first, 0);
            range.setEnd(annotationAtStart ? second : reading, annotationAtStart ? 1 : 2);
            window.getSelection = () => ({ rangeCount: 1, getRangeAt: () => range });
            const highlights = window.hoshiHighlights;
            assert.equal(highlights.prepareHighlightSelection(), true);
            window.getSelection = () => null;
            const result = highlights.createHighlight('yellow', 'ruby-boundary');
            assert.equal(result?.action, 'created');
            assert.equal(result.text, annotationAtStart ? '々' : '瑞');
            assert.equal(result.offset, annotationAtStart ? 2 : 1);
            assert.equal(result.start, annotationAtStart ? 2 : 1);
            assert.equal(highlights.highlights.get('ruby-boundary').wrappers.map(node => node.textContent).join(''), result.text);
            assert.equal(reading.textContent, 'みず');
        }
    });

    test(`${sourceUrl.pathname.split('/').pop()} persists ruby and edits exact raw ranges through pending selection`, () => {
        const body = new TestElement('body');
        body.appendChild(new TestText('あ 、𠮟'));
        const ruby = new TestElement('ruby');
        const base = new TestElement('span');
        const bold = new TestElement('b'); bold.appendChild(new TestText('東'));
        base.appendChild(bold); base.appendChild(new TestText('京'));
        ruby.appendChild(base);
        const rp = new TestElement('rp'); rp.appendChild(new TestText('(')); ruby.appendChild(rp);
        const rt = new TestElement('rt'); rt.appendChild(new TestText('とうきょう')); ruby.appendChild(rt);
        body.appendChild(ruby);
        body.appendChild(new TestText('、東京'));
        const { reader, window, document } = loadReader(body, sourceUrl, {
            highlightsScript: fs.readFileSync(new URL('../../main/assets/hoshi-web/reader/highlights.js', import.meta.url), 'utf8'),
        });
        reader.buildNodeOffsets();
        const highlights = window.hoshiHighlights;
        const select = (offset, length) => {
            const segments = highlights.collectSegments(offset, length);
            const range = document.createRange();
            range.setStart(segments[0].node, segments[0].start);
            range.setEnd(segments.at(-1).node, segments.at(-1).end);
            window.getSelection = () => ({ rangeCount: 1, getRangeAt: () => range, removeAllRanges() {} });
        };
        select(4, 2);
        assert.equal(highlights.prepareHighlightSelection(), true);
        window.getSelection = () => null;
        const created = highlights.createHighlight('yellow', 'ruby');
        assert.equal(created.start, 2);
        assert.equal(created.offset, 4);
        assert.equal(created.text, '東京');
        assert.equal(created.textFurigana, '東京(とうきょう)');
        select(3, 3);
        const overlap = highlights.createHighlight('blue', 'overlap');
        assert.equal(overlap.action, 'created');
        assert.equal(overlap.text, '𠮟東京');
        assert.equal(overlap.textFurigana, '𠮟東京(とうきょう)');
        select(7, 2);
        assert.equal(highlights.createHighlight('pink', 'repeated').textFurigana, null);
        assert.equal(highlights.highlights.size, 3);
        select(4, 2);
        assert.equal(highlights.createHighlight('green', 'unused').action, 'recolored');
        assert.equal(highlights.highlights.get('ruby').color, 'green');
        assert.equal(highlights.highlights.size, 3);
        select(4, 2);
        assert.equal(highlights.createHighlight('green', 'unused').action, 'removed');
        assert.equal(highlights.highlights.size, 2);
        select(0, 9);
        assert.equal(highlights.createHighlight('yellow', 'full').text, 'あ 、𠮟東京、東京');
        // Reloading persisted data must also rebuild exact-range identity.
        const restoredBody = new TestElement('body');
        restoredBody.appendChild(new TestText('あ 、𠮟東京、東京'));
        const restored = loadReader(restoredBody, sourceUrl, {
            highlightsScript: fs.readFileSync(new URL('../../main/assets/hoshi-web/reader/highlights.js', import.meta.url), 'utf8'),
        });
        const records = [{ id: 'saved', color: 'blue', offset: 3, text: '𠮟東京' }];
        const continuous = sourceUrl === readerContinuousUrl;
        restored.window.hoshiHighlights.applyHighlights(continuous ? { 0: records } : records);
        const root = continuous ? restored.reader.chapterRoot() : restoredBody;
        assert.equal(restored.window.hoshiHighlights.findHighlight(3, 3, root), 'saved');
        assert.equal(restored.window.hoshiHighlights.findHighlight(3, 2, root), null);
    });
}

for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
    test(`${sourceUrl.pathname.split('/').pop()} search highlight uses normalized offsets and stays transient`, () => {
        const body = new TestElement('body');
        body.appendChild(new TestText('前「𠮟 、'));
        const ruby = new TestElement('ruby');
        ruby.appendChild(new TestText('猫'));
        const rt = new TestElement('rt'); rt.appendChild(new TestText('ねこ')); ruby.appendChild(rt);
        body.appendChild(ruby);
        body.appendChild(new TestText('。」後'));
        const registry = new Map();
        const { reader, window } = loadReader(body, sourceUrl, {
            css: { highlights: registry },
            highlightsScript: fs.readFileSync(new URL('../../main/assets/hoshi-web/reader/highlights.js', import.meta.url), 'utf8'),
        });
        reader.buildNodeOffsets();
        const highlights = window.hoshiHighlights;
        highlights.showSearchHighlight(1, 2);
        const text = () => Array.from(registry.get('hoshi-search') ?? [], range =>
            range.startContainer.textContent.slice(range.startOffset, range.endOffset)).join('');
        assert.equal(text(), '𠮟 、猫');
        assert.equal(highlights.highlights.size, 0);
        highlights.showSearchHighlight(3, 1);
        assert.equal(text(), '後');
        highlights.showSearchHighlight(2, 0);
        assert.equal(text(), '');
        highlights.showSearchHighlight(1, 2);
        highlights.clearSearchHighlight();
        assert.equal(text(), '');
        highlights.showSearchHighlight(1, 2);
        reader.paginate('forward');
        assert.equal(text(), '');
        highlights.showSearchHighlight(1, 2);
        reader.highlightSasayakiCue({ id: 'cue', start: 3, length: 1 }, false);
        assert.equal(text(), '𠮟 、猫');
        reader.highlightSasayakiCue({ id: 'cue', start: 3, length: 1 }, true);
        assert.equal(text(), '');
    });
}


for (const vertical of [true, false]) {
    test(`continuous ${vertical ? 'vertical' : 'horizontal'} navigation scrolls only the inset body viewport`, () => {
        const body = new TestElement('body');
        body.rect = vertical ? testRect(0, 800, 48, 432) : testRect(80, 720, 0, 480);
        body.clientWidth = vertical ? 384 : 480;
        body.clientHeight = vertical ? 800 : 640;
        body.scrollWidth = vertical ? 2_000 : 480;
        body.scrollHeight = vertical ? 800 : 2_000;
        const { reader, window } = loadReader(body, readerContinuousUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
        });

        assert.equal(reader.paginate('forward'), 'scrolled');
        assert.equal(body.scrollLeft, vertical ? -384 : 0);
        assert.equal(body.scrollTop, vertical ? 0 : 640);
        assert.equal(window.scrollX, 0);
        assert.equal(window.scrollY, 0);
        assert.equal(reader.sasayakiScrollTargetForRect(testRect(100, 120, 400, 420)), vertical ? -396 : 660);
        assert.equal(reader.sasayakiCueRectIsVisible(testRect(10, 30, 440, 460)), false);
        assert.equal(reader.sasayakiCueRectIsVisible(testRect(100, 120, 100, 120)), true);
    });

    test(`continuous progress measures the inset ${vertical ? 'right' : 'top'} content edge`, () => {
        const body = new TestElement('body');
        body.rect = vertical ? testRect(0, 800, 48, 432) : testRect(80, 720, 0, 480);
        const before = new TestText('先');
        before.rects = [vertical ? testRect(0, 20, 460, 480) : testRect(30, 50)];
        const text = new TestText('前後');
        text.rangeRects = (start, end) => (vertical
            ? [testRect(0, 20, 440, 460), testRect(0, 20, 400, 420)]
            : [testRect(50, 70), testRect(100, 120)]).slice(start, end);
        body.appendChild(before);
        body.appendChild(text);
        const { reader, document } = loadReader(body, readerContinuousUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
        });
        let ranges = 0;
        const createRange = document.createRange;
        document.createRange = () => {
            ranges++;
            return createRange();
        };

        assert.equal(reader.calculateProgress(), 2 / 3);
        assert.equal(ranges, 1);
    });
}

for (const vertical of [false, true]) {
    test(`whole-book native scroll reports chapter-local positions in ${vertical ? 'vertical' : 'horizontal'} writing`, () => {
        const body = new TestElement('body');
        const sections = [0, 1].map(index => {
            const section = new TestElement('section');
            section.dataset.hoshiChapter = String(index);
            body.appendChild(section);
            for (const text of ['本文', '海']) section.appendChild(new TestText(text));
            return section;
        });
        const axisRect = (start, end) => vertical ? testRect(0, 100, 480 - end, 480 - start) : testRect(start, end);
        let offset = 0;
        for (const [i, section] of sections.entries()) {
            section.getBoundingClientRect = () => axisRect(i * 1000 - offset, (i + 1) * 1000 - offset);
            section.childNodes.forEach((node, j) => {
                node.rangeRects = () => [axisRect(i * 1000 + j * 200 - offset, i * 1000 + j * 200 + 20 - offset)];
            });
        }
        const timers = new Map();
        let nextTimer = 0;
        const { reader, window } = loadReader(body, readerContinuousUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
            setTimeout(callback, delay) { timers.set(++nextTimer, { callback, delay }); return nextTimer; },
            clearTimeout(id) { timers.delete(id); },
        });
        const reports = [];
        window.HoshiReaderScroll = { postProgress: (...args) => reports.push(args) };
        reader.initialize();
        reader.notifyRestoreComplete();
        const scroll = body.listeners.get('scroll');
        const run = delay => {
            const [id, timer] = [...timers].find(([, timer]) => timer.delay === delay);
            timers.delete(id);
            timer.callback();
        };
        assert.equal(reader.positionOnExit(), null);
        offset = 1100;
        body[vertical ? 'scrollLeft' : 'scrollTop'] = vertical ? -offset : offset;
        assert.deepEqual({ ...reader.positionOnExit() }, { chapterIndex: 1, progress: 2 / 3 });
        scroll();
        scroll();
        assert.equal(timers.size, 2);
        run(80);
        assert.deepEqual(reports, [['restore-token', 1, 2 / 3, false]]);
        run(180);
        assert.deepEqual(reports[1], ['restore-token', 1, 2 / 3, true]);
        assert.equal(reader.positionOnExit(), null);
        assert.equal(reader.nodeStartOffsets.get(sections[1].firstChild), 0);
        assert.equal(reader.nodeStartOffsets.get(sections[0].firstChild), 0);
        offset = 0;
        assert.deepEqual({ ...reader.visiblePosition() }, { chapterIndex: 0, progress: 0 });
    });
}

test('continuous scroll reuses chapter counts and probes logarithmically many text ranges', () => {
    const body = new TestElement('body');
    const count = 1024;
    let reads = 0;
    for (let index = 0; index < count; index++) {
        const text = new TestText('𠮟、山');
        text.rangeRects = () => {
            reads++;
            return [testRect((index - 550) * 20, (index - 549) * 20)];
        };
        body.appendChild(text);
    }
    const { reader } = loadReader(body, readerContinuousUrl, { writingMode: 'horizontal-tb' });
    reader.buildNodeOffsets();
    reader.createWalker = () => assert.fail('scroll must reuse the current chapter text index');
    assert.equal(reader.visiblePosition().progress, 550 / count);
    assert.ok(reads < 20, `measured ${reads} text ranges`);
});

test('direct jumps scope duplicate fragments to their destination and drop superseded restores', async () => {
    const body = new TestElement('body');
    const targets = [];
    for (const index of [0, 1]) {
        const section = new TestElement('section');
        section.dataset.hoshiChapter = String(index);
        const target = new TestElement('p');
        target.dataset.hoshiId = 'same-id';
        targets.push(target);
        section.appendChild(target);
        section.querySelectorAll = query => query.includes('[data-hoshi-id]') ? [target] : [];
        body.appendChild(section);
    }
    const restoreMessages = [];
    const { reader, window } = loadReader(body, readerContinuousUrl, { initialChapterIndex: 1, restoreMessages });
    window.hoshiSelection = { options: {} };
    reader.initialize();
    const first = reader.jumpToChapter(0, 0, 'same-id', 'first');
    const second = reader.jumpToChapter(1, 0, 'same-id', 'second');
    assert.equal(await first, false);
    assert.equal(await second, true);
    assert.equal(targets[0].scrollIntoViewCalls, undefined);
    assert.equal(targets[1].scrollIntoViewCalls.length, 1);
    assert.deepEqual(restoreMessages, ['second']);
    assert.equal(window.hoshiSelection.options.nativeSelectionToken, 'second');
    assert.equal(await reader.jumpToChapter(2, 0, 'same-id', 'missing'), false);
    assert.equal(window.hoshiSelection.options.nativeSelectionToken, 'second');
});

for (const sourceUrl of [readerPaginatedUrl, readerContinuousUrl]) {
    test(`${sourceUrl.pathname} skips repeated images but retains ordinary image stops`, () => {
        const body = new TestElement('body');
        body.scrollHeight = 4000;
        body.appendChild(new TestText('一'));
        const repeated = imgAt(900, 1300);
        repeated.src = '../images/divider.jpg';
        const ordinary = imgAt(1720, 2100);
        ordinary.src = '../images/art.jpg';
        body.appendChild(repeated);
        body.appendChild(ordinary);
        const continuous = sourceUrl === readerContinuousUrl;
        const { reader, window } = loadReader(body, sourceUrl, { writingMode: continuous ? 'horizontal-tb' : 'vertical-rl' });
        window.hoshiReaderMediaSemantics.setImageReferenceCounts({ 'images/divider.jpg': 3, 'images/art.jpg': 2 });
        reader.pageHeight = 800;
        assert.deepEqual(Array.from(reader.sasayakiMediaElements()), [ordinary]);
        if (!continuous) assert.equal(reader.sasayakiMediaStopsToChapterEnd().length, 1);
        assert.equal(body.querySelectorAll('img').length, 2);
    });
}

for (const vertical of [true, false]) {
    test(`page starts retain image pages and stop at the last whole page (${vertical ? 'vertical' : 'horizontal'})`, () => {
        const body = new TestElement('body');
        body.scrollTop = 0;
        body.scrollLeft = 0;
        body.scrollHeight = 4250;
        body.scrollWidth = 4250;
        const intro = new TestText('𠮟가、');
        intro.rects = [{ top: 20, bottom: 60, left: 20, right: 60, width: 40, height: 40 }];
        const tail = new TestText('終');
        tail.rects = [{ top: 4000, bottom: 4100, left: 4000, right: 4100, width: 100, height: 100 }];
        body.appendChild(intro);
        body.appendChild(tail);
        const { reader, window } = loadReader(body, readerPaginatedUrl, { writingMode: vertical ? 'vertical-rl' : 'horizontal-tb' });
        reader.pageHeight = 800;
        reader.pageWidth = 800;
        reader.buildNodeOffsets();
        const starts = reader.calculatePageStarts();
        assert.deepEqual(Array.from(starts), [0, 2, 2, 2, 2]);
        const messages = [];
        window.hoshiReaderPageReporting = true;
        window.HoshiReaderPage = { postMessage: (token, page) => messages.push([token, page]) };
        reader.refreshSasayakiCuePresentation = () => {};
        reader.setPagePosition(reader.getScrollContext(), 3450);
        assert.equal(reader.getPagePosition(reader.getScrollContext()), 3200);
        assert.equal(reader.currentPage(), 4);
        assert.deepEqual(messages, [['restore-token', 4]]);
    });
}

test('page starts use code point boundaries and only measure characters crossing a page', () => {
    const body = new TestElement('body');
    body.scrollTop = 0;
    body.scrollHeight = 2400;
    const node = new TestText('𠮟、가終');
    node.rects = [testRect(10, 40), testRect(810, 840)];
    body.appendChild(node);
    const { reader, document } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildNodeOffsets();
    let characterReads = 0;
    const createRange = document.createRange;
    document.createRange = () => {
        const range = createRange();
        const original = range.getClientRects.bind(range);
        range.getClientRects = () => {
            if (range.endOffset - range.startOffset <= 2) {
                characterReads++;
                assert.notEqual(range.startOffset, 1, 'never split a surrogate pair');
                const top = range.startOffset < 3 ? 10 : 810;
                return [testRect(top, top + 40)];
            }
            return original();
        };
        return range;
    };
    assert.deepEqual(Array.from(reader.calculatePageStarts()), [0, 1]);
    assert.ok(characterReads <= 3, 'binary search only the crossing node');
    const empty = new TestElement('body');
    empty.scrollTop = 0;
    empty.scrollHeight = 800;
    const emptyReader = loadReader(empty).reader;
    emptyReader.pageHeight = 800;
    emptyReader.buildNodeOffsets();
    assert.deepEqual(Array.from(emptyReader.calculatePageStarts()), [0]);
});

for (const vertical of [true, false]) {
    test(`page starts ignore trailing punctuation overflowing the previous page (${vertical ? 'vertical' : 'horizontal'})`, () => {
        const body = new TestElement('body');
        body.scrollHeight = body.scrollWidth = 2400;
        const rect = start => vertical ? testRect(start, start + 30)
            : testRect(10, 40, start, start + 30);
        const hanging = new TestText('前。　');
        hanging.rangeRects = (start, end) => [rect(750), rect(784), rect(818)].slice(start, end);
        const previousColumn = new TestText('残り');
        previousColumn.rects = [rect(30)];
        const nextPage = new TestText('次頁');
        nextPage.rects = [rect(850)];
        body.appendChild(hanging);
        body.appendChild(previousColumn);
        body.appendChild(nextPage);
        const { reader } = loadReader(body, readerPaginatedUrl, {
            writingMode: vertical ? 'vertical-rl' : 'horizontal-tb',
        });
        reader.pageHeight = reader.pageWidth = 800;
        reader.buildNodeOffsets();
        assert.deepEqual(Array.from(reader.calculatePageStarts()), [0, 3]);
    });
}

test('current page reporting never scans chapter geometry, including rounded whole pages', () => {
    const body = new TestElement('body');
    body.scrollTop = 0;
    body.scrollHeight = 4250;
    const { reader, window } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildPaginationMetrics = () => { throw new Error('page reporting must not build metrics'); };
    const messages = [];
    window.hoshiReaderPageReporting = true;
    window.HoshiReaderPage = { postMessage: (token, page) => messages.push(page) };
    for (const scroll of [0, 799.2, 800.8, 1600, 3199.2, 3200.8]) {
        body.scrollTop = scroll;
        reader.notifyPageChanged();
    }
    assert.deepEqual(messages, [0, 1, 1, 2, 4, 4]);
});

test('pagination metrics reuse indexed character counts and one geometry Range', () => {
    const body = new TestElement('body');
    for (let i = 0; i < 200; i++) {
        const node = new TestText('𠮟る、本文');
        node.rect = testRect(10, 40);
        body.appendChild(node);
    }
    const { reader, document } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildNodeOffsets();
    let counts = 0, ranges = 0;
    const walk = document.createTreeWalker;
    const furigana = reader.isFurigana;
    document.createTreeWalker = () => { throw new Error('geometry must reuse the indexed nodes'); };
    reader.isFurigana = () => { throw new Error('ruby filtering already ran while indexing'); };
    const count = reader.countChars.bind(reader);
    reader.countChars = text => { counts++; return count(text); };
    const create = document.createRange;
    document.createRange = () => { ranges++; return create(); };
    assert.equal(reader.buildPaginationMetrics().totalChars, 800);
    assert.equal(counts, 0, 'the unchanged text index already owns the counts');
    assert.equal(ranges, 1, 'do not allocate a live Range for every text node');
    body.firstChild.nodeValue = '新';
    document.createTreeWalker = walk;
    reader.isFurigana = furigana;
    reader.buildNodeOffsets();
    assert.equal(reader.buildPaginationMetrics().totalChars, 797, 'reindexing replaces cached counts');
});

test('pagination batches adjacent single-character geometry without changing node bounds', () => {
    const body = new TestElement('body');
    const nodes = Array.from({ length: 96 }, (_, index) => {
        const node = new TestText('文');
        node.rects = [testRect(index * 5, index * 5 + 4)];
        body.appendChild(node);
        return node;
    });
    const { reader, document } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildNodeOffsets();
    let reads = 0;
    const create = document.createRange;
    document.createRange = () => {
        const range = create();
        range.getClientRects = () => {
            reads++;
            const start = nodes.indexOf(range.startNode);
            const end = nodes.indexOf(range.endNode);
            return nodes.slice(start, end + 1).flatMap(node => node.rects);
        };
        return range;
    };
    const metrics = reader.buildPaginationMetrics();
    assert.deepEqual(Array.from(metrics.textRanges, entry => [entry.node, entry.start, entry.end]),
        nodes.map((node, index) => [node, index * 5, index * 5 + 4]));
    assert.ok(reads <= 3, 'a range may read up to 32 adjacent one-character nodes together');
});

test('ambiguous character batches fall back to individual geometry', () => {
    const body = new TestElement('body');
    const first = new TestText('一'); first.rects = [testRect(20, 40)];
    const second = new TestText('二'); second.rects = [testRect(820, 840), testRect(850, 860)];
    body.appendChild(first); body.appendChild(second);
    const { reader, document } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildNodeOffsets();
    const create = document.createRange;
    document.createRange = () => {
        const range = create();
        range.getClientRects = () => range.startNode === range.endNode
            ? range.startNode.rects : [...first.rects, ...second.rects];
        return range;
    };
    const entries = reader.buildPaginationMetrics().textRanges;
    assert.deepEqual(Array.from(entries, entry => [entry.start, entry.end]), [[20, 40], [820, 860]]);
});

test('page boundaries binary-search Unicode without indexing every character', () => {
    const body = new TestElement('body');
    body.scrollHeight = 3200;
    const text = '𠮟、あ'.repeat(2000);
    const node = new TestText(text);
    node.rects = [testRect(10, 40), testRect(810, 840), testRect(1610, 1640)];
    body.appendChild(node);
    const { reader, document } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildNodeOffsets();
    reader.buildPaginationMetrics();
    let predicates = 0, geometry = 0, normalizedLength = 0;
    const predicate = reader.isMatchableChar.bind(reader);
    reader.isMatchableChar = char => { predicates++; return predicate(char); };
    const count = reader.countChars.bind(reader);
    reader.countChars = text => { normalizedLength += text.length; return count(text); };
    const create = document.createRange;
    document.createRange = () => {
        const range = create();
        range.getClientRects = () => {
            geometry++;
            assert.notEqual(range.startOffset % 4, 1, 'start must not split a surrogate pair');
            assert.notEqual(range.endOffset % 4, 1, 'end must not split a surrogate pair');
            const top = range.startOffset < 2400 ? 10 : range.startOffset < 5600 ? 810 : 1610;
            return [testRect(top, top + 30)];
        };
        return range;
    };
    assert.deepEqual(Array.from(reader.calculatePageStarts()), [0, 1200, 2800]);
    assert.ok(geometry <= 30, 'only binary-search the two page boundaries');
    assert.equal(predicates, 0, 'do not call a JS character predicate for the whole node');
    assert.ok(normalizedLength <= text.length, 'page prefixes must not repeatedly recount earlier pages');
});

test('page boundary counting yields through a large collapsed prefix', () => {
    const body = new TestElement('body'); body.scrollHeight = 1600;
    const node = new TestText('𠮟 、'.repeat(40000));
    node.rects = [testRect(10, 40), testRect(810, 840)];
    body.appendChild(node);
    const { reader, document } = loadReader(body);
    reader.pageHeight = 800;
    reader.buildNodeOffsets(); reader.buildPaginationMetrics();
    const count = reader.countChars.bind(reader);
    reader.countChars = text => {
        assert.ok(text.length <= 4096, 'count long prefixes in bounded chunks');
        return count(text);
    };
    const create = document.createRange;
    document.createRange = () => {
        const range = create();
        range.getClientRects = () => [testRect(range.startOffset < 120000 ? 10 : 810,
            range.startOffset < 120000 ? 40 : 840)];
        return range;
    };
    const steps = reader.pageStartSteps();
    let step, yields = 0;
    do { step = steps.next(); if (!step.done) yields++; } while (!step.done);
    assert.deepEqual(Array.from(step.value), [0, 30000]);
    assert.ok(yields >= 25, 'a long prefix must let the cooperative driver yield');
});

for (const mode of [readerPaginatedUrl, readerContinuousUrl]) {
    test(`${mode.pathname} loads the selected font before exposing document layout`, async () => {
        const events = [];
        const { reader, window, document } = loadReader(new TestElement('body'), mode, {
            mediaSemanticsScript: `window.hoshiReaderMediaSemantics = {
                loadImageReferenceCounts() { return Promise.resolve(); },
                setupReaderImages() { return Promise.resolve(); }
            };`,
            restoreScripts: 'window.__restored = true;',
        });
        let loaded;
        document.fonts.load = font => {
            assert.equal(font, 'italic 600 43px \"CustomFont\"');
            events.push('font');
            return new Promise(resolve => { loaded = resolve; });
        };
        const style = window.getComputedStyle;
        window.getComputedStyle = (...args) => ({ ...style(...args), fontStyle: 'italic', fontWeight: '600',
            fontSize: '43px', fontFamily: 'CustomFont, serif',
            getPropertyValue: name => name === '--hoshi-preload-face' ? '\"CustomFont\"' : '' });
        window.hoshiReaderDocumentPreparation = { resume() { events.push('layout'); } };
        reader.initialize();
        for (let i = 0; i < 20; i++) await Promise.resolve();
        assert.deepEqual(events, ['font']);
        assert.equal(window.__restored, undefined);
        loaded();
        for (let i = 0; i < 30; i++) await Promise.resolve();
        assert.deepEqual(events, ['font', 'layout']);
        assert.equal(window.__restored, true);
    });
}

test('publisher and fallback fonts are not explicitly preloaded', () => {
    const { window, document } = loadReader(new TestElement('body'));
    const style = window.getComputedStyle;
    window.getComputedStyle = (...args) => ({ ...style(...args), fontFamily: 'Publisher, CjkOnly',
        getPropertyValue: () => '' });
    document.fonts.load = () => { throw new Error('an unused publisher or fallback face must not be loaded'); };
    assert.equal(window.hoshiReaderViewport.preloadBodyFont(), null);
});

for (const scheduling of ['postTask', 'messageChannel', 'timer']) {
    test(`cooperative measurement uses ${scheduling} tasks and resumes after foreground work`, async () => {
        const body = new TestElement('body');
        body.scrollHeight = 2400;
        for (let i = 0; i < 120; i++) {
            const text = new TestText('𠮟日本語');
            text.rect = testRect(i * 16, i * 16 + 15, 0, 100);
            body.appendChild(text);
        }
        const tasks = [];
        const { reader, window } = loadReader(body, readerPaginatedUrl, { setTimeout: callback => tasks.push(callback) });
        reader.pageHeight = 800;
        reader.buildNodeOffsets();
        const expected = Array.from(reader.calculatePageStarts());
        reader.paginationMetrics = null;
        let allowed = false;
        let clock = 0;
        let channels = 0;
        let closedPorts = 0;
        window.performance = { now: () => clock += 4 };
        window.HoshiReaderPages = { canMeasure: () => allowed };
        window.requestIdleCallback = () => { throw new Error('counting must not wait for repeated idle periods'); };
        if (scheduling === 'postTask') window.scheduler = { postTask(callback, options) {
            assert.equal(options.priority, 'background');
            tasks.push(callback);
        } };
        if (scheduling === 'messageChannel') window.MessageChannel = class {
            constructor() {
                channels++;
                this.port1 = { close: () => closedPorts++ };
                this.port2 = { close: () => closedPorts++, postMessage: () => tasks.push(() => this.port1.onmessage()) };
            }
        };
        const pending = reader.calculatePageStartsForMeasurement();
        await Promise.resolve();
        assert.equal(reader.paginationMetrics, null);
        assert.equal(tasks.length, 1);
        tasks.shift()();
        await Promise.resolve();
        assert.equal(reader.paginationMetrics, null);
        allowed = true;
        let completed = false;
        pending.then(() => { completed = true; });
        let turns = 0;
        while (!completed && turns++ < 100) {
            if (tasks.length) tasks.shift()();
            await Promise.resolve();
        }
        assert.ok(completed);
        assert.ok(turns > 3, 'large scans must yield between batches');
        assert.deepEqual(Array.from(await pending), expected);
        assert.equal(closedPorts, channels * 2, 'fallback ports must be released after every task');
    });
}

test('whole-book native selection splits chapter-local highlight offsets and restores each span independently', () => {
    const body = new TestElement('body');
    const sections = ['猫𠮟犬', '犬𠮟猫'].map((text, index) => {
        const section = body.appendChild(new TestElement('section'));
        section.dataset.hoshiChapter = String(index);
        section.appendChild(new TestText(text));
        return section;
    });
    const { reader, document, window } = loadReader(body, readerContinuousUrl, {
        highlightsScript: fs.readFileSync(new URL('../../main/assets/hoshi-web/reader/highlights.js', import.meta.url), 'utf8'),
    });
    reader.initialize();
    const range = document.createRange();
    range.setStart(sections[0].firstChild, 1);
    range.setEnd(sections[1].firstChild, 3);
    window.getSelection = () => ({ rangeCount: 1, getRangeAt: () => range, removeAllRanges() {} });
    const h = window.hoshiHighlights;
    const result = h.createHighlight('yellow', 'first');
    assert.equal(result.action, 'batch');
    const [a, b] = result.changes;
    assert.deepEqual([a.chapterIndex, a.start, a.offset, a.text], [0, 1, 1, '𠮟犬']);
    assert.deepEqual([b.chapterIndex, b.start, b.offset, b.text], [1, 0, 0, '犬𠮟']);
    assert.notEqual(a.id, b.id);
    h.removeHighlight(a.id);
    h.removeHighlight(b.id);
    h.applyHighlights({ 0: [{ ...a, color: 'yellow' }], 1: [{ ...b, color: 'yellow' }] });
    for (const record of [a, b]) {
        const entry = h.highlights.get(record.id);
        assert.equal(entry.root, sections[record.chapterIndex]);
        assert.equal(entry.wrappers.map(wrapper => wrapper.textContent).join(''), record.text);
    }
    const existing = h.highlights.get(b.id).wrappers[0];
    h.reconcileBookHighlights({ 1: [{ ...b, color: 'pink' }] });
    assert.equal(h.highlights.has(a.id), false);
    assert.equal(h.highlights.get(b.id).wrappers[0], existing);
    assert.equal(existing.classList.contains('hoshi-highlight-pink'), true);
});

for (const eInk of [false, true]) {
    test(`whole-book ${eInk ? 'e-ink' : 'inline'} narration follows source chapter while browsing another`, () => {
        const body = new TestElement('body');
        const sections = ['東京', '大阪'].map((text, index) => {
            const section = body.appendChild(new TestElement('section'));
            section.dataset.hoshiChapter = String(index);
            section.appendChild(new TestText(text));
            return section;
        });
        const { reader } = loadReader(body, readerContinuousUrl);
        reader.initialize();
        const seen = [];
        const createWalker = reader.createWalker.bind(reader);
        reader.createWalker = root => { seen.push(root); return createWalker(root); };
        reader.isEInkMode = () => eInk;
        for (const chapterIndex of [1, 0]) {
            const cue = { id: 'same-id', start: 0, length: 2, chapterIndex };
            reader.applySasayakiCues([cue]);
            reader.highlightSasayakiCue(cue, false);
            const target = eInk ? reader.cueGeometryRanges.get(cue.id)[0].startContainer :
                reader.cueWrappers.get(cue.id)[0];
            assert.equal(target.textContent, chapterIndex === 1 ? '大阪' : '東京');
            assert.equal(target.parentElement.closest('[data-hoshi-chapter]'), sections[chapterIndex]);
            assert.equal(reader.activeChapterIndex, 0);
            assert.equal(seen.every(root => root === sections[chapterIndex]), true);
            seen.length = 0;
        }
    });
}
