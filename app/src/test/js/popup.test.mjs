import assert from 'node:assert/strict';
import fs from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const popupSourceUrl = new URL('../../main/assets/hoshi-web/popup/popup.js', import.meta.url);
const japaneseLanguageUrl = new URL('../../main/assets/hoshi-web/shared/language-ja.js', import.meta.url);
const japaneseSelectionUrl = new URL('../../main/assets/hoshi-web/shared/selection-ja.js', import.meta.url);
const sharedSelectionUrl = new URL('../../main/assets/hoshi-web/shared/selection.js', import.meta.url);

class FakeContainer {
    constructor() {
        this.listeners = new Map();
        this.clickAttached = false;
    }

    addEventListener(type, listener) {
        const listeners = this.listeners.get(type) ?? [];
        listeners.push(listener);
        this.listeners.set(type, listeners);
    }

    dispatch(type, event) {
        (this.listeners.get(type) ?? []).forEach((listener) => listener(event));
    }
}

class FakeElement {
    constructor(matches = [], tagName = 'div') {
        this.attributes = new Map();
        this.children = [];
        this.className = '';
        this.classList = {
            contains: (name) => this.className.split(' ').includes(name),
            add: (...names) => {
                this.className = [...new Set([...this.className.split(' ').filter(Boolean), ...names])].join(' ');
            },
            toggle: (name, enabled) => {
                const names = new Set(this.className.split(' ').filter(Boolean));
                if (enabled) names.add(name); else names.delete(name);
                this.className = [...names].join(' ');
            },
        };
        this.childProbeWidth = undefined;
        this.dataset = {};
        this.disabled = false;
        this.matches = new Set(matches);
        this.nodeType = 1;
        this.isConnected = true;
        this.parentElement = null;
        this.probeWidth = 100;
        this.textContent = '';
        this.style = {
            properties: new Map(),
            setProperty(name, value) {
                this.properties.set(name, value);
            },
        };
        this.tagName = tagName.toUpperCase();
    }

    setAttribute(name, value) {
        const stringValue = String(value);
        this.attributes.set(name, stringValue);
        if (name.startsWith('data-')) {
            const dataKey = name.slice(5).replace(/-([a-z])/g, (_, letter) => letter.toUpperCase());
            this.dataset[dataKey] = stringValue;
        }
    }

    getAttribute(name) {
        return this.attributes.get(name) ?? null;
    }

    hasAttribute(name) {
        return this.attributes.has(name);
    }

    appendChild(child) {
        child.parentElement = this;
        if (this.childProbeWidth !== undefined) {
            child.probeWidth = this.childProbeWidth;
        }
        this.children.push(child);
        return child;
    }

    append(...children) {
        children.forEach((child) => this.appendChild(child));
    }

    replaceChildren(...children) {
        this.children = [];
        this.append(...children);
    }

    get childNodes() {
        return this.children;
    }

    set innerHTML(value) {
        if (value === '') this.children = [];
    }

    querySelectorAll() {
        return [];
    }

    addEventListener(type, listener) {
        const listeners = this.listeners?.get(type) ?? [];
        listeners.push(listener);
        this.listeners ??= new Map();
        this.listeners.set(type, listeners);
    }

    dispatch(type, event = {}) {
        (this.listeners?.get(type) ?? []).forEach((listener) => listener(event));
    }

    getBoundingClientRect() {
        return {
            x: 0,
            y: 0,
            left: 0,
            top: 0,
            right: this.probeWidth,
            bottom: 0,
            width: this.probeWidth,
            height: 0,
        };
    }

    closest(selector) {
        const selectors = selector.split(',').map((item) => item.trim());
        return selectors.some((item) => this.matches.has(item) || item === this.tagName.toLowerCase()) ? this : null;
    }

    remove() {
        if (this.parentElement?.children) {
            this.parentElement.children = this.parentElement.children.filter((child) => child !== this);
        }
        this.isConnected = false;
    }
}

function popupContext({
    loadJapaneseLanguageAsset = false,
    loadSelectionAssets = false,
    htmlZoom = '1',
    htmlProbeWidth = 100,
    bodyProbeWidth = 100,
    duplicateStates = {},
    kanjiResult = null,
    getEntry = null,
    lookupRedirect = () => null,
    commitLookupRedirect = () => {},
    sourceHistoryRestored = () => {},
    historyNavigated = () => {},
    mine = () => true,
    fetchImpl = async () => ({ json: async () => ({ type: 'audioSourceList', audioSources: [] }) }),
} = {}) {
    const documentElement = new FakeElement();
    documentElement.childProbeWidth = htmlProbeWidth;
    const body = new FakeContainer();
    body.children = [];
    body.appendChild = function(element) {
        element.parentElement = body;
        element.probeWidth = bodyProbeWidth;
        body.children.push(element);
        return element;
    };
    const documentListeners = new Map();
    const entriesContainer = new FakeElement();
    const searchTextContainer = new FakeElement();
    const overlay = new FakeElement();
    const document = {
        body,
        documentElement,
        addEventListener(type, listener) {
            const listeners = documentListeners.get(type) ?? [];
            listeners.push(listener);
            documentListeners.set(type, listeners);
        },
        dispatch(type, event) {
            (documentListeners.get(type) ?? []).forEach((listener) => listener(event));
        },
        createElement(tagName) {
            return new FakeElement([], tagName);
        },
        createTextNode(text) {
            return { nodeType: 3, textContent: text, parentElement: null };
        },
        getElementById(id) {
            return id === 'entries-container' ? entriesContainer : id === 'search-text' ? searchTextContainer : null;
        },
        scrollingElement: { scrollTop: 0, scrollHeight: 0, clientHeight: 0 },
        querySelectorAll() {
            return [];
        },
        querySelector(selector) {
            return selector === '.overlay' ? overlay : null;
        },
    };
    const selectTextCalls = [];
    const tapOutsideMessages = [];
    const mineEntryMessages = [];
    const duplicateCheckMessages = [];
    const showNotesMessages = [];
    const playWordAudioMessages = [];
    const kanjiRedirectMessages = [];
    const kanjiRedirectCommittedMessages = [];
    let currentDuplicateStates = duplicateStates;
    const window = {
        scrollX: 0,
        scrollY: 0,
        scanLength: 24,
        addEventListener() {},
        getSelection() { return { toString: () => '' }; },
        hoshiSelection: {
            selectText(...args) {
                selectTextCalls.push(args);
                return '位置';
            },
        },
    };
    const context = {
        console,
        document,
        URLSearchParams,
        fetch: fetchImpl,
        setTimeout,
        clearTimeout,
        getComputedStyle(target) {
            return { zoom: target === documentElement ? htmlZoom : '1' };
        },
        Node: { TEXT_NODE: 3 },
        webkit: {
            messageHandlers: {
                lookupRedirect: { postMessage: lookupRedirect },
                lookupRedirectCommitted: { postMessage: commitLookupRedirect },
                sourceHistoryRestored: { postMessage: sourceHistoryRestored },
                historyNavigated: { postMessage: historyNavigated },
                tapOutside: {
                    postMessage(message) {
                        tapOutsideMessages.push(message);
                    },
                },
                popupScrolled: {
                    postMessage() {},
                },
                mineEntry: {
                    postMessage(message) {
                        mineEntryMessages.push(message);
                        return mine(message);
                    },
                },
                duplicateCheck: {
                    postMessage(message) {
                        duplicateCheckMessages.push(message);
                        return typeof currentDuplicateStates === 'function' ? currentDuplicateStates(message) : currentDuplicateStates;
                    },
                },
                showNotes: {
                    postMessage(message) {
                        showNotesMessages.push(message);
                        return true;
                    },
                },
                playWordAudio: {
                    postMessage(message) {
                        playWordAudioMessages.push(message);
                    },
                },
                kanjiRedirect: {
                    postMessage(message) {
                        kanjiRedirectMessages.push(message);
                        return typeof kanjiResult === 'function' ? kanjiResult(message) : kanjiResult;
                    },
                },
                kanjiRedirectCommitted: {
                    postMessage(message) {
                        kanjiRedirectCommittedMessages.push(message);
                    },
                },
                getEntry: {
                    postMessage(index, resultKey) {
                        return getEntry?.(index, resultKey) ?? null;
                    },
                },
            },
        },
        window,
        requestAnimationFrame(callback) {
            callback();
            return 1;
        },
    };
    window.webkit = context.webkit;
    if (loadJapaneseLanguageAsset) {
        vm.runInNewContext(fs.readFileSync(japaneseLanguageUrl, 'utf8'), context);
    }
    if (loadSelectionAssets) {
        vm.runInNewContext(fs.readFileSync(japaneseSelectionUrl, 'utf8'), context);
        vm.runInNewContext(fs.readFileSync(sharedSelectionUrl, 'utf8'), context);
    }
    vm.runInNewContext(fs.readFileSync(popupSourceUrl, 'utf8'), context);
    return {
        context,
        body,
        document,
        selectTextCalls,
        tapOutsideMessages,
        mineEntryMessages,
        duplicateCheckMessages,
        showNotesMessages,
        playWordAudioMessages,
        kanjiRedirectMessages,
        kanjiRedirectCommittedMessages,
        entriesContainer,
        searchTextContainer,
        setDuplicateStates(value) { currentDuplicateStates = value; },
    };
}

test('Anki aggregate glossary excludes categorized dictionaries while explicit glossaries retain them', () => {
    const { context } = popupContext();
    // Render plain glossary text with a minimal DOM; exercise both real glossary builders.
    context.document.createElement = () => ({
        children: [],
        hasAttribute: () => false,
        setAttribute() {},
        appendChild(child) { this.children.push(child); },
        get innerHTML() { return this.children.map(child => child.textContent).join(''); },
    });
    context.window.lookupEntries = [{ glossaries: [
        { dictionary: 'Excluded [2026]', content: 'hidden from aggregate', definitionTags: 'n' },
        { dictionary: 'Included', content: 'included definition', definitionTags: 'n' },
    ] }];
    context.window.excludedDictionaries = ['Excluded [2026]'];
    context.window.dictionaryStyles = {
        'Excluded [2026]': '.excluded { color: red; }',
        Included: '.included { color: blue; }',
    };

    const aggregate = context.constructGlossaryHtml(0);
    assert.doesNotMatch(aggregate, /Excluded|hidden from aggregate|\.excluded/);
    assert.match(aggregate, /\(1, n, Included\)/);
    assert.match(aggregate, /included definition/);
    assert.match(aggregate, /\.included/);
    const single = context.constructSingleGlossaryHtml(0);
    assert.match(single['Excluded [2026]'], /hidden from aggregate/);
    assert.match(single.Included, /included definition/);

    const entry = context.window.lookupEntries[0];
    assert.equal(context.duplicateValuesForEntry(entry, 0).selectionDetails, undefined);
    context.window.selectionPreview = 'Glossaries';
    const details = JSON.parse(context.duplicateValuesForEntry(entry, 0).selectionDetails);
    assert.equal(details.glossary, aggregate);
    assert.deepEqual(JSON.parse(details.singleGlossaries), { ...single });
    context.window.hoshiSelection = { selection: { text: 'chosen' } };
    const selected = context.duplicateValuesForEntry(entry, 0);
    assert.equal(selected['{popup-selection-text}'], 'chosen');
    assert.equal(selected.selectionDetails, undefined);
    context.window.usesSelectedGlossary = true;
    context.window.glossaryPreview = 'Glossaries';
    const fallback = context.duplicateValuesForEntry(entry, 0);
    assert.equal(fallback['{selected-glossary}'], '');
    assert.equal(JSON.parse(fallback.selectionDetails).glossary, aggregate);
    vm.runInContext("selectedDictionaries[0] = { name: 'Included' };", context);
    const selectedDetails = JSON.parse(context.duplicateValuesForEntry(entry, 0).selectionDetails);
    assert.equal(selectedDetails.selectedDictionary, 'Included');
    assert.equal(selectedDetails.glossary, undefined);
    assert.deepEqual(JSON.parse(selectedDetails.singleGlossaries), { Included: single.Included });

    context.window.excludedDictionaries = ['Excluded [2026]', 'Included'];
    assert.doesNotMatch(context.constructGlossaryHtml(0), /<li|<style>/);
    context.window.excludedDictionaries = [];
    assert.match(context.constructGlossaryHtml(0), /hidden from aggregate/);
    assert.equal(context.window.lookupEntries[0].glossaries.length, 2);
});

function redirectReply(firstEntry, resultKey = 'redirect-1') {
    return { resultKey, count: 1, firstEntry };
}

test('source text renders code points and redirects exact suffix with matched highlight and scroll preservation', async () => {
    const requests = [];
    const entry = { expression: '𠮟る', reading: 'しかる', matched: '𠮟る', glossaries: [], frequencies: [], pitches: [] };
    const setup = popupContext({
        htmlZoom: '2',
        lookupRedirect: (query, resultKey) => { requests.push([query, resultKey]); return redirectReply(entry); },
    });
    setup.context.window.replacePopupResults(0, [], '前𠮟る 後', null, false, 'initial-source');
    const source = setup.searchTextContainer;
    assert.equal(source.hidden, false);
    assert.deepEqual(source.children.map(span => span.textContent), ['前', '𠮟', 'る', ' ', '後']);
    setup.document.scrollingElement.scrollTop = 147;
    await source.onclick({ target: source.children[1], stopPropagation() {} });
    await flushAsyncWork();
    assert.deepEqual(requests, [['𠮟る 後', 'initial-source']]);
    assert.deepEqual(source.children.map(span => span.classList.contains('matched')), [false, true, true, false, false]);
    assert.equal(setup.document.scrollingElement.scrollTop, 147);
    assert.equal(setup.entriesContainer.children[0].dataset.entryIndex, '0');
    setup.context.redirect(1);
    assert.equal(setup.document.scrollingElement.scrollTop, 0);
});

test('source text touch target bypasses generic selection and outside dismissal', () => {
    const setup = popupContext();
    const target = new FakeElement(['#search-text']);
    assert.equal(setup.context.handlePopupTap(target, 10, 10), false);
    assert.deepEqual(setup.tapOutsideMessages, []);
    assert.deepEqual(setup.selectTextCalls, []);
});

for (const popupScale of [0.8, 1, 2]) test(`source redirect retains visual scroll at scale ${popupScale} while later results load`, async () => {
    const entry = { expression: '猫', reading: 'ねこ', matched: '猫', glossaries: [], frequencies: [], pitches: [] };
    let entryRequests = 0;
    let finishRenderingEntry;
    const setup = popupContext({
        htmlZoom: String(popupScale),
        lookupRedirect: () => ({ resultKey: 'redirect-1', count: 2, firstEntry: entry }),
        getEntry: (index, resultKey) => {
            assert.equal(index, 1);
            assert.equal(resultKey, 'redirect-1');
            entryRequests++;
            return new Promise(resolve => { finishRenderingEntry = resolve; });
        },
    });
    const viewportHeight = 600;
    const sourceHeight = 240;
    const entries = setup.entriesContainer;
    const source = setup.searchTextContainer;
    let top = 0;
    function clamp(value) {
        // Model browser scroll bounds from visible source and current/minimum entry height.
        const minimumHeight = (parseFloat(entries.style.minHeight) || 0) / 100 * viewportHeight * popupScale;
        const entriesHeight = Math.max(entries.children.length ? 900 : 0, minimumHeight);
        const contentHeight = (source.hidden ? 0 : sourceHeight) + entriesHeight;
        return Math.max(0, Math.min(value, contentHeight - viewportHeight));
    }
    Object.defineProperty(setup.document.scrollingElement, 'scrollTop', {
        get: () => top = clamp(top),
        set: value => { top = clamp(value); },
    });
    Object.defineProperty(entries, 'innerHTML', {
        set(value) {
            if (value === '') entries.children = [];
            top = clamp(top);
        },
    });

    setup.context.window.replacePopupResults(0, [], '猫後');
    entries.appendChild(new FakeElement());
    setup.document.scrollingElement.scrollTop = 180;
    await source.onclick({ target: source.children[0], stopPropagation() {} });
    assert.equal(entryRequests, 1);
    assert.equal(entries.children.length, 1);
    assert.equal(setup.document.scrollingElement.scrollTop, 180);

    finishRenderingEntry(entry);
    await flushAsyncWork();
    assert.equal(entries.children[0].dataset.entryIndex, '0');
    assert.equal(setup.document.scrollingElement.scrollTop, 180);

    setup.context.window.replacePopupResults(0, []);
    setup.document.scrollingElement.scrollTop = 180;
    assert.equal(setup.document.scrollingElement.scrollTop, 0);
    assert.equal(entries.style.minHeight, '');
});

for (const [text, firstIndex, secondIndex, offsets] of [
    ['猫と猫', 0, 2, [0, 2]],
    ['𠮟猫と猫', 1, 3, [2, 4]],
]) test(`source history restores repeated-word highlights and UTF-16 mining offsets for ${text}`, async () => {
    const entry = { expression: '猫', reading: 'ねこ', matched: '猫', glossaries: [], frequencies: [], pitches: [] };
    const restored = [];
    const histories = [];
    let redirects = 0;
    const setup = popupContext({
        lookupRedirect: () => redirectReply(entry, `lookup-${++redirects}`),
        sourceHistoryRestored: (offset, resultKey) => restored.push([offset, resultKey]),
        historyNavigated: state => histories.push({ ...state }),
    });
    setup.context.window.replacePopupResults(0, [], text, null, false, 'initial');
    const source = setup.searchTextContainer;
    const highlighted = () => source.children.flatMap((span, index) => span.classList.contains('matched') ? [index] : []);
    await source.onclick({ target: source.children[firstIndex], stopPropagation() {} });
    await flushAsyncWork();
    await source.onclick({ target: source.children[secondIndex], stopPropagation() {} });
    await flushAsyncWork();
    assert.deepEqual(highlighted(), [secondIndex]);
    setup.context.window.navigateBack();
    assert.deepEqual(highlighted(), [firstIndex]);
    assert.deepEqual(restored, [[offsets[0], 'lookup-2']]);
    setup.context.window.navigateForward();
    assert.deepEqual(highlighted(), [secondIndex]);
    assert.deepEqual(restored, offsets.map(offset => [offset, 'lookup-2']));
    assert.deepEqual(histories, [
        { resultKey: 'lookup-2', backCount: 1, forwardCount: 1 },
        { resultKey: 'lookup-2', backCount: 2, forwardCount: 0 },
    ]);
});

test('ordinary popup history does not emit source restoration messages', () => {
    const restored = [];
    const setup = popupContext({ sourceHistoryRestored: offset => restored.push(offset) });
    setup.context.window.replacePopupResults(0, []);
    setup.context.redirect(0);
    setup.context.window.navigateBack();
    assert.deepEqual(restored, []);
});

test('source history restores initial mining offset and null after a non-suffix glossary redirect', async () => {
    const entry = { expression: '猫', reading: 'ねこ', matched: '猫', glossaries: [], frequencies: [], pitches: [] };
    const restored = [];
    const setup = popupContext({ lookupRedirect: () => redirectReply(entry), sourceHistoryRestored: offset => restored.push(offset) });
    setup.context.window.replacePopupResults(0, [], '猫と猫', 0);
    const source = setup.searchTextContainer;
    await source.onclick({ target: source.children[2], stopPropagation() {} });
    await flushAsyncWork();
    setup.context.window.navigateBack();
    assert.deepEqual(restored, [0]);
    setup.context.window.navigateForward();
    setup.context.redirect(0);
    assert.equal(source.children.some(span => span.classList.contains('matched')), false);
    setup.context.window.navigateBack();
    setup.context.window.navigateForward();
    assert.deepEqual(restored, [0, 2, 2, null]);
    setup.context.redirect(0, 0, '猫');
    setup.context.redirect(0, 0, '犬');
    setup.context.window.navigateBack();
    assert.equal(restored.at(-1), 2);
});

test('reset or replacement discards pending source redirect replies', async () => {
    for (const reset of [true, false]) {
        let resolveLookup;
        const commits = [];
        const setup = popupContext({
            lookupRedirect: () => new Promise(resolve => { resolveLookup = resolve; }),
            commitLookupRedirect: id => commits.push(id),
        });
        setup.context.window.replacePopupResults(0, [], '猫後');
        const pending = setup.searchTextContainer.onclick({ target: setup.searchTextContainer.children[0], stopPropagation() {} });
        if (reset) setup.context.window.resetPopupResults();
        setup.context.window.replacePopupResults(0, [], '新しい文');
        resolveLookup(redirectReply({ matched: '猫' }));
        await pending;
        assert.deepEqual(commits, []);
        assert.equal(setup.context.window.entryCount, 0);
        assert.equal(setup.searchTextContainer.children.map(span => span.textContent).join(''), '新しい文');
        assert.equal(setup.searchTextContainer.children.some(span => span.classList.contains('matched')), false);
    }
});

test('later source tap invalidates an earlier lookup awaiting redirect', async () => {
    let resolveFirstLookup;
    const commits = [];
    const entry = { expression: '犬', reading: 'いぬ', matched: '犬', glossaries: [], frequencies: [], pitches: [] };
    const setup = popupContext({
        lookupRedirect: query => query === '猫犬'
            ? new Promise(resolve => { resolveFirstLookup = resolve; })
            : redirectReply(entry, 'second'),
        commitLookupRedirect: id => commits.push(id),
    });
    setup.context.window.replacePopupResults(0, [], '猫犬');
    const source = setup.searchTextContainer;
    const first = source.onclick({ target: source.children[0], stopPropagation() {} });
    await flushAsyncWork();
    const second = source.onclick({ target: source.children[1], stopPropagation() {} });
    await second;
    assert.deepEqual(source.children.map(span => span.classList.contains('matched')), [false, true]);

    resolveFirstLookup(redirectReply(entry, 'first'));
    await first;
    assert.deepEqual(commits, ['second']);
    assert.deepEqual(source.children.map(span => span.classList.contains('matched')), [false, true]);
});

test('glossary redirect supersedes a pending source redirect and seeds its result', async () => {
    let resolveSource;
    const commits = [];
    const entry = { expression: '犬', reading: 'いぬ', matched: '犬', glossaries: [] };
    const setup = popupContext({
        lookupRedirect: query => query === '猫犬'
            ? new Promise(resolve => { resolveSource = resolve; })
            : redirectReply(entry, 'glossary'),
        commitLookupRedirect: id => commits.push(id),
    });
    setup.context.window.replacePopupResults(0, [], '猫犬');
    const source = setup.searchTextContainer;
    const pending = source.onclick({ target: source.children[0], stopPropagation() {} });
    await flushAsyncWork();
    const glossary = new FakeElement();
    setup.context.renderStructuredContent(glossary, { tag: 'a', href: '?query=%E7%8A%AC', content: '犬' });
    await glossary.children[0].onclick({ preventDefault() {}, stopPropagation() {} });
    resolveSource(redirectReply(entry, 'source'));
    await pending;
    assert.deepEqual(commits, ['glossary']);
    assert.equal(setup.context.window.lookupEntries[0], entry);
    assert.equal(source.children.some(span => span.classList.contains('matched')), false);
});

test('Kanji redirect invalidates a source lookup awaiting redirect', async () => {
    let resolveLookup;
    const entry = { expression: '猫', reading: 'ねこ', matched: '猫', glossaries: [], frequencies: [], pitches: [] };
    const setup = popupContext({
        lookupRedirect: () => new Promise(resolve => { resolveLookup = resolve; }),
        getEntry: () => entry,
    });
    setup.context.window.replacePopupResults(0, [], '猫犬');
    const pending = setup.searchTextContainer.onclick({
        target: setup.searchTextContainer.children[0],
        stopPropagation() {},
    });
    await flushAsyncWork();

    setup.context.redirectKanji({ character: '犬', entries: [] });
    resolveLookup(redirectReply(entry));
    await pending;

    assert.equal(setup.entriesContainer.children[0].classList.contains('kanji-entry'), true);
});

test('source zero-result lookup preserves results highlight and scroll; replacement and reset clear source', async () => {
    let found = true;
    let calls = 0;
    const entry = { expression: '猫', reading: 'ねこ', matched: '猫', glossaries: [], frequencies: [], pitches: [] };
    const setup = popupContext({ lookupRedirect: () => { calls++; return found ? redirectReply(entry) : null; } });
    setup.context.window.replacePopupResults(0, [], '猫後');
    setup.context.window.replacePopupResults(0, [], '猫後');
    const source = setup.searchTextContainer;
    assert.equal(source.children.length, 2);
    await source.onclick({ target: source.children[0], stopPropagation() {} });
    await flushAsyncWork();
    const rendered = setup.entriesContainer.children.slice();
    found = false;
    setup.document.scrollingElement.scrollTop = 89;
    await source.onclick({ target: source.children[1], stopPropagation() {} });
    assert.equal(calls, 2);
    assert.deepEqual(setup.entriesContainer.children, rendered);
    assert.deepEqual(source.children.map(span => span.classList.contains('matched')), [true, false]);
    assert.equal(setup.document.scrollingElement.scrollTop, 89);
    setup.context.window.replacePopupResults(0, []);
    assert.equal(source.hidden, true);
    assert.equal(source.children.length, 0);
    setup.context.window.replacePopupResults(0, [], '猫');
    setup.context.window.resetPopupResults();
    assert.equal(source.hidden, true);
    assert.equal(source.children.length, 0);
});

async function flushAsyncWork(turns = 8) {
    for (let turn = 0; turn < turns; turn++) {
        await Promise.resolve();
    }
}

function touchEvent(target, x, y, cancelable = false) {
    return {
        target,
        touches: [{ clientX: x, clientY: y }],
        changedTouches: [{ clientX: x, clientY: y }],
        cancelable,
        defaultPrevented: false,
        preventDefault() {
            this.defaultPrevented = true;
        },
    };
}

function clickEvent(target, x, y) {
    return {
        target,
        clientX: x,
        clientY: y,
        defaultPrevented: false,
        preventDefault() {
            this.defaultPrevented = true;
        },
    };
}

function descendants(element) {
    const out = [];
    for (const child of element.children ?? []) {
        out.push(child);
        out.push(...descendants(child));
    }
    return out;
}

test('popup touch tap selects text even when WebView suppresses the follow-up click', () => {
    const { context, selectTextCalls, tapOutsideMessages } = popupContext();
    const container = new FakeContainer();
    const target = new FakeElement(['.glossary-content']);

    context.installPopupTapHandlers(container);
    container.dispatch('touchstart', touchEvent(target, 48, 148));
    const end = touchEvent(target, 48, 148, true);
    container.dispatch('touchend', end);

    assert.equal(selectTextCalls.length, 1);
    assert.deepEqual(selectTextCalls[0], [48, 148, 24, 48, 148]);
    assert.equal(tapOutsideMessages.length, 0);
    assert.equal(end.defaultPrevented, true);
});

test('popup tap coordinates ignore user body zoom when popup scale is active', () => {
    const { context, selectTextCalls } = popupContext({
        htmlZoom: '0.95',
        htmlProbeWidth: 95,
        bodyProbeWidth: 104.5,
    });
    const container = new FakeContainer();
    const target = new FakeElement(['.glossary-content']);

    context.installPopupTapHandlers(container);
    container.dispatch('click', clickEvent(target, 45.35555648803711, 233.93334197998047));

    assert.equal(selectTextCalls.length, 1);
    assert.deepEqual(
        selectTextCalls[0],
        [45.35555648803711, 233.93334197998047, 24, 45.35555648803711, 233.93334197998047],
    );
});

test('popup geometry keeps scaled visual positions in the scroll coordinate space', () => {
    const { context, document } = popupContext({ htmlZoom: '1.5' });
    document.scrollingElement = { scrollTop: 615 };
    context.window.scrollX = 10;
    context.window.scrollY = 20;
    const entry = new FakeElement();
    entry.offsetTop = 615;
    entry.getBoundingClientRect = () => ({ top: 307 });
    const scrollCalls = [];
    entry.scrollIntoView = (options) => scrollCalls.push(options);

    assert.equal(context.window.hoshiPopupGeometry.elementDocumentTop(entry), 922);
    context.window.hoshiPopupGeometry.scrollElementToTop(entry);
    assert.equal(scrollCalls.length, 1);
    assert.equal(scrollCalls[0].block, 'start');
    assert.equal(scrollCalls[0].inline, 'nearest');
    assert.equal(scrollCalls[0].behavior, 'instant');
    assert.deepEqual(
        JSON.parse(JSON.stringify(context.window.hoshiPopupGeometry.bridgeSelectionRect({
            x: 100,
            y: 200,
            width: 40,
            height: 20,
        }))),
        { x: 155, y: 310, width: 60, height: 30 },
    );
    assert.deepEqual(
        JSON.parse(JSON.stringify(context.window.hoshiPopupGeometry.visualViewportPointToLayout(300, 150))),
        { x: 200, y: 100 },
    );
});

test('popup fixed layout coordinates use CSS zoom even when DOM rects already include zoom', () => {
    const { context } = popupContext({ htmlZoom: '1.6', htmlProbeWidth: 160 });
    const geometry = context.window.hoshiPopupGeometry;

    assert.equal(geometry.bridgeRectScale(), 1, 'Chromium DOM rects need no native bridge correction');
    assert.deepEqual(
        JSON.parse(JSON.stringify(geometry.visualViewportPointToLayout(320, 160))),
        { x: 200, y: 100 },
    );
});

test('popup touch tap suppresses the duplicate click generated for the same tap', () => {
    const { context, selectTextCalls } = popupContext();
    const container = new FakeContainer();
    const target = new FakeElement(['.glossary-content']);

    context.installPopupTapHandlers(container);
    container.dispatch('touchstart', touchEvent(target, 48, 148));
    container.dispatch('touchend', touchEvent(target, 48, 148, true));
    const duplicateClick = clickEvent(target, 49, 149);
    container.dispatch('click', duplicateClick);

    assert.equal(selectTextCalls.length, 1);
    assert.equal(duplicateClick.defaultPrevented, true);
});

test('popup touch tap lets interactive controls keep their click behavior', () => {
    const { context, selectTextCalls, tapOutsideMessages } = popupContext();
    const container = new FakeContainer();
    const target = new FakeElement(['summary']);

    context.installPopupTapHandlers(container);
    container.dispatch('touchstart', touchEvent(target, 48, 148));
    const end = touchEvent(target, 48, 148, true);
    container.dispatch('touchend', end);
    const click = clickEvent(target, 48, 148);
    container.dispatch('click', click);

    assert.equal(selectTextCalls.length, 0);
    assert.equal(tapOutsideMessages.length, 0);
    assert.equal(end.defaultPrevented, false);
    assert.equal(click.defaultPrevented, false);
});

test('popup click still selects text when there was no touch fallback', () => {
    const { context, selectTextCalls } = popupContext();
    const container = new FakeContainer();
    const target = new FakeElement(['.glossary-content']);

    context.installPopupTapHandlers(container);
    container.dispatch('click', clickEvent(target, 48, 148));

    assert.equal(selectTextCalls.length, 1);
});

test('popup content blank area click posts tapOutside through the document handler', () => {
    const { document, tapOutsideMessages } = popupContext();
    const target = new FakeElement();

    document.dispatch('click', clickEvent(target, 48, 480));

    assert.deepEqual(tapOutsideMessages, [null]);
});

test('popup viewport blank area click posts tapOutside when it misses body content', () => {
    const { document, tapOutsideMessages } = popupContext();

    document.dispatch('click', clickEvent(document.documentElement, 48, 640));

    assert.deepEqual(tapOutsideMessages, [null]);
});

test('popup action controls remain DOM buttons even if a legacy native button flag is present', () => {
    const { context } = popupContext();

    context.window.nativePopupButtons = true;
    const audioSlot = context.createButtonSlot('audio', 0);
    const mineSlot = context.createButtonSlot('mine', 1, false);
    const circleSlot = context.createButtonSlot('mine', 2, true, 'format-circle', 'circle-small');

    assert.equal(audioSlot.tagName, 'BUTTON');
    assert.equal(audioSlot.type, 'button');
    assert.equal(audioSlot.getAttribute('aria-label'), 'Play audio');
    assert.equal(audioSlot.children.length, 1);
    assert.equal(audioSlot.children[0].className, 'button-slot-icon');
    assert.equal(mineSlot.tagName, 'BUTTON');
    assert.equal(mineSlot.disabled, true);
    assert.equal(circleSlot.dataset.formatId, 'format-circle');
    assert.match(circleSlot.style.properties.get('--button-icon-url'), /add_circle\.svg/);
});

test('popup renders ordered format buttons with independent icon and disabled state', () => {
    const { context } = popupContext();
    context.window.ankiBackendAvailable = true;
    context.window.ankiFormats = [
        { id: 'word', icon: 'square', isValid: true },
        { id: 'sentence', icon: 'circle-small', isValid: false },
        { id: 'listening', icon: 'diamond', isValid: true },
    ];
    const container = new FakeElement();

    const formats = context.appendAnkiFormatButtons(container, 4);
    const mineButtons = descendants(container).filter((button) => button.dataset.kind === 'mine');

    assert.equal(formats.length, 3);
    assert.deepEqual(container.children.map((button) => button.dataset.formatId), ['word', 'sentence', 'listening']);
    assert.equal(mineButtons[0].disabled, false);
    assert.equal(mineButtons[1].disabled, true);
    assert.match(mineButtons[1].style.properties.get('--button-icon-url'), /add_circle\.svg/);
    assert.match(mineButtons[2].style.properties.get('--button-icon-url'), /diamond\.svg/);
});

test('popup places Anki formats before audio and keeps each notes action with its format', async () => {
    const { context } = popupContext({
        duplicateStates: { word: true, sentence: true },
    });
    context.window.audioSources = ['https://example.com/audio'];
    context.window.ankiBackendAvailable = true;
    context.window.allowDupes = false;
    context.window.disableShowNotes = false;
    context.window.ankiFormats = [
        { id: 'word', icon: 'square', isValid: true },
        { id: 'sentence', icon: 'circle', isValid: true },
    ];
    context.window.lookupEntries = [{ expression: '猫', reading: '猫' }];

    const header = context.createEntryHeader({ expression: '猫', reading: '猫' }, 0);
    await Promise.resolve();
    const buttons = header.children.find((child) => child.className === 'header-buttons');

    assert.deepEqual(
        buttons.children.map((child) => child.dataset.formatId || child.dataset.kind),
        ['word', 'sentence', 'audio'],
    );
    const [wordActions, sentenceActions, audioButton] = buttons.children;
    assert.equal(wordActions.className, 'anki-format-actions');
    assert.deepEqual(wordActions.children.map((child) => child.dataset.kind), ['notes', 'mine']);
    assert.equal(wordActions.children[0].hidden, false);
    assert.equal(sentenceActions.className, 'anki-format-actions');
    assert.deepEqual(sentenceActions.children.map((child) => child.dataset.kind), ['mine', 'notes']);
    assert.equal(sentenceActions.children[1].dataset.placement, 'above');
    assert.equal(sentenceActions.children[1].hidden, false);
    assert.equal(audioButton.dataset.kind, 'audio');
});

test('audio candidate menu preserves source order, numbers duplicate names, and shares selection with mining', async () => {
    const requestedTargets = [];
    const setup = popupContext({
        fetchImpl: async (requestUrl) => {
            const target = decodeURIComponent(requestUrl.split('url=')[1]);
            requestedTargets.push(target);
            const audioSources = target.startsWith('local://')
                ? [{ name: 'NHK16 1', url: 'local-exact.opus' }]
                : [
                    { name: 'Voice', url: 'remote-a.mp3' },
                    { name: 'Voice', url: 'remote-b.mp3' },
                ];
            return { json: async () => ({ type: 'audioSourceList', audioSources }) };
        },
    });
    const { context, mineEntryMessages, playWordAudioMessages } = setup;
    context.window.audioSources = [
        { name: 'Local', url: 'local://?term={term}&reading={reading}' },
        { name: 'Remote', url: 'remote://?term={term}&reading={reading}' },
    ];
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', glossaries: [] }];

    const initialMenu = await context.getAudioMenu(0);

    assert.deepEqual([...initialMenu.names], ['Local: NHK16 1', 'Remote: Voice', 'Remote: Voice 2']);
    assert.equal(initialMenu.selected, -1);
    assert.deepEqual(requestedTargets, ['local://?term=%E7%8C%AB&reading=%E3%81%AD%E3%81%93', 'remote://?term=%E7%8C%AB&reading=%E3%81%AD%E3%81%93']);

    await context.playEntryAudio(0, 1);
    assert.equal(playWordAudioMessages.at(-1).url, 'remote-a.mp3');
    assert.equal((await context.getAudioMenu(0)).selected, 1);

    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'format-a');
    assert.equal(mineEntryMessages.at(-1).payload.audio, 'remote-a.mp3');
    assert.equal(requestedTargets.length, 2);
});

test('audio candidate loading continues after an enabled source fails', async () => {
    const requestedTargets = [];
    const { context } = popupContext({
        fetchImpl: async (requestUrl) => {
            const target = decodeURIComponent(requestUrl.split('url=')[1]);
            requestedTargets.push(target);
            if (target.startsWith('broken://')) {
                throw new Error('source unavailable');
            }
            return {
                json: async () => ({
                    type: 'audioSourceList',
                    audioSources: [{ name: 'Voice', url: 'working.mp3' }],
                }),
            };
        },
    });
    context.window.audioSources = [
        { name: 'Broken', url: 'broken://?term={term}&reading={reading}' },
        { name: 'Working', url: 'working://?term={term}&reading={reading}' },
    ];
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];

    const menu = await context.getAudioMenu(0);

    assert.deepEqual([...menu.names], ['Working: Voice']);
    assert.deepEqual(requestedTargets, [
        'broken://?term=%E7%8C%AB&reading=%E3%81%AD%E3%81%93',
        'working://?term=%E7%8C%AB&reading=%E3%81%AD%E3%81%93',
    ]);
});

test('audio candidate cache is cleared when popup results reset', async () => {
    let requestCount = 0;
    const { context } = popupContext({
        fetchImpl: async () => ({
            json: async () => ({
                type: 'audioSourceList',
                audioSources: [{ name: 'Voice', url: `audio-${++requestCount}.mp3` }],
            }),
        }),
    });
    context.window.audioSources = [{ name: 'Remote', url: 'remote://?term={term}&reading={reading}' }];
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];

    assert.deepEqual([...(await context.getAudioMenu(0)).names], ['Remote: Voice']);
    assert.equal(requestCount, 1);

    context.window.resetPopupResults();
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];
    assert.deepEqual([...(await context.getAudioMenu(0)).names], ['Remote: Voice']);
    assert.equal(requestCount, 2);
});

test('pending audio selection cannot leak across popup reset', async () => {
    let requestCount = 0;
    let resolveFirstRequest;
    const { context, playWordAudioMessages } = popupContext({
        fetchImpl: async () => {
            requestCount += 1;
            if (requestCount === 1) {
                return await new Promise((resolve) => {
                    resolveFirstRequest = () => resolve({
                        json: async () => ({
                            type: 'audioSourceList',
                            audioSources: [{ name: 'Old', url: 'old.mp3' }],
                        }),
                    });
                });
            }
            return {
                json: async () => ({
                    type: 'audioSourceList',
                    audioSources: [{ name: 'New', url: 'new.mp3' }],
                }),
            };
        },
    });
    context.window.audioSources = [{ name: 'Remote', url: 'remote://?term={term}&reading={reading}' }];
    context.window.lookupEntries = [{ expression: '旧', reading: 'きゅう' }];

    const pendingPlayback = context.playEntryAudio(0);
    context.window.resetPopupResults();
    context.window.lookupEntries = [{ expression: '新', reading: 'しん' }];
    resolveFirstRequest();
    await pendingPlayback;

    assert.deepEqual(playWordAudioMessages, []);
    await context.playEntryAudio(0);
    assert.equal(playWordAudioMessages.at(-1).url, 'new.mp3');
});

test('long pressing audio opens the candidate menu without also playing the default', async () => {
    const setup = popupContext({
        fetchImpl: async () => ({
            json: async () => ({ type: 'audioSourceList', audioSources: [{ name: 'Voice', url: 'voice.mp3' }] }),
        }),
    });
    const { body, context, playWordAudioMessages } = setup;
    context.window.audioSources = [{ name: 'Remote', url: 'remote://?term={term}&reading={reading}' }];
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];
    const audioSlot = context.createButtonSlot('audio', 0);
    const event = {
        clientX: 12,
        clientY: 16,
        preventDefault() {},
        stopPropagation() {},
    };

    audioSlot.dispatch('pointerdown', event);
    await new Promise((resolve) => setTimeout(resolve, 425));
    await flushAsyncWork();
    audioSlot.dispatch('pointerup', event);
    audioSlot.dispatch('click', event);

    assert.equal(body.children.some((child) => child.className === 'audio-candidate-menu'), true);
    assert.deepEqual(playWordAudioMessages, []);
});

test('audio candidate menu renders localized disabled empty state', async () => {
    const { body, context } = popupContext();
    context.window.audioSources = [{ name: 'Remote', url: 'remote://?term={term}&reading={reading}' }];
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];
    context.window.noAudioFoundText = '未找到音频';
    const anchor = new FakeElement();

    await context.showAudioCandidateMenu(0, anchor);

    const menu = body.children.find((child) => child.className === 'audio-candidate-menu');
    assert.equal(menu.children.length, 1);
    assert.equal(menu.children[0].textContent, '未找到音频');
    assert.equal(menu.children[0].disabled, true);
});

test('duplicate refresh updates every format and creates or removes show-notes buttons', async () => {
    const setup = popupContext({
        duplicateStates: {
            word: { isDuplicate: true, hasRemoteNote: false },
            sentence: { isDuplicate: false, hasRemoteNote: false },
            listening: { isDuplicate: true, hasRemoteNote: true },
        },
    });
    const { context } = setup;
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', matched: '猫' }];
    context.window.ankiBackendAvailable = true;
    context.window.allowDupes = false;
    context.window.disableShowNotes = false;
    context.window.ankiFormats = [
        { id: 'word', icon: 'square', isValid: true },
        { id: 'sentence', icon: 'circle', isValid: true },
        { id: 'listening', icon: 'diamond', isValid: true },
    ];
    const container = new FakeElement();
    context.appendAnkiFormatButtons(container, 0);
    const notesButtons = descendants(container).filter((button) => button.dataset.kind === 'notes');

    assert.deepEqual(notesButtons.map((button) => button.style.display), ['none', 'none', 'none']);

    await context.refreshAnkiDuplicateStates(0, container);

    const mineButtons = descendants(container).filter((button) => button.dataset.kind === 'mine');
    assert.deepEqual(mineButtons.map((button) => button.dataset.state), ['duplicate', 'default', 'duplicate']);
    assert.deepEqual(mineButtons.map((button) => button.disabled), [true, false, true]);
    assert.equal(descendants(container).filter((button) => button.dataset.kind === 'notes' && !button.hidden).length, 1);
    assert.deepEqual(notesButtons.map((button) => button.style.display), ['none', 'none', '']);
    assert.match(mineButtons[2].style.properties.get('--button-icon-url'), /diamond_fill\.svg/);

    setup.setDuplicateStates({ word: false, sentence: false, listening: false });
    await context.refreshAnkiDuplicateStates(0, container);
    assert.equal(descendants(container).filter((button) => button.dataset.kind === 'notes' && !button.hidden).length, 0);
    assert.deepEqual(notesButtons.map((button) => button.style.display), ['none', 'none', 'none']);
    assert.deepEqual(mineButtons.map((button) => button.disabled), [false, false, false]);
});

function miningPopup(options = {}) {
    const setup = popupContext({ duplicateStates: { word: false, sentence: false }, ...options });
    Object.assign(setup.context.window, {
        allowDupes: true,
        preventAccidentalDuplicates: true,
        useAnkiConnect: true,
        ankiBackendAvailable: true,
        ankiFormats: [
            { id: 'word', icon: 'square', isValid: true },
            { id: 'sentence', icon: 'circle', isValid: true },
        ],
    });
    mountMiningEntries(setup);
    return setup;
}

function mountMiningEntries(setup, expressions = ['猫', '犬']) {
    const { context, entriesContainer } = setup;
    context.window.lookupEntries = expressions.map(expression => ({
        expression, reading: expression, matched: expression,
        frequencies: [], pitches: [], rules: [], glossaries: [],
    }));
    context.window.entryCount = expressions.length;
    setup.containers = expressions.map((_, index) => {
        const container = new FakeElement();
        container.dataset.entryIndex = String(index);
        context.appendAnkiFormatButtons(container, index);
        entriesContainer.appendChild(container);
        return container;
    });
    setup.mineButton = (index = 0, formatId = 'word') => descendants(setup.containers[index])
        .find(button => button.dataset.kind === 'mine' && button.dataset.formatId === formatId);
}

for (const existingNote of [false, true]) {
    test(`mining guard locks a successful format immediately with existing note=${existingNote}`, async () => {
        const setup = miningPopup({ duplicateStates: { word: existingNote, sentence: false } });
        const { context, containers, mineButton, mineEntryMessages } = setup;
        await context.refreshAnkiDuplicateStates(0, containers[0]);
        assert.equal(mineButton().disabled, false);

        await context.mineEntryAtIndex(0, 'word', containers[0]);

        assert.equal(mineButton().disabled, true);
        assert.match(mineButton().style.properties.get('--button-icon-url'), /check_box\.svg/);
        assert.equal(mineButton(0, 'sentence').disabled, false);
        assert.equal(mineButton(1).disabled, false);
        await context.refreshAnkiDuplicateStates(0, containers[0]);
        await context.mineEntryAtIndex(0, 'word', containers[0]);
        assert.equal(mineEntryMessages.length, 1);
        await context.mineEntryAtIndex(0, 'sentence', containers[0]);
        await context.mineEntryAtIndex(1, 'word', containers[1]);
        assert.deepEqual(mineEntryMessages.map(message => message.formatId), ['word', 'sentence', 'word']);
    });
}

test('mining guard survives a duplicate response arriving during an in-flight request', async () => {
    let finishMining, finishDuplicateCheck;
    const setup = miningPopup({ mine: () => new Promise(resolve => { finishMining = resolve; }) });
    const { context, containers, mineButton, mineEntryMessages } = setup;
    setup.setDuplicateStates(() => new Promise(resolve => { finishDuplicateCheck = resolve; }));
    const staleRefresh = context.refreshAnkiDuplicateStates(0, containers[0]);
    const mining = context.mineEntryAtIndex(0, 'word', containers[0]);
    const repeated = context.mineEntryAtIndex(0, 'word', containers[0]);
    assert.equal(mineEntryMessages.length, 1);

    finishDuplicateCheck({ word: false, sentence: false });
    await staleRefresh;
    assert.equal(mineButton().disabled, true);
    assert.equal(mineButton(0, 'sentence').disabled, true);
    setup.setDuplicateStates({ word: false, sentence: false });
    finishMining(true);
    await mining;
    await repeated;
    assert.equal(mineButton().disabled, true);
    assert.equal(mineButton(0, 'sentence').disabled, false);
});

for (const failure of ['false', 'exception']) {
    test(`mining guard permits retry after ${failure}`, async () => {
        let calls = 0;
        const setup = miningPopup({ mine: () => {
            if (++calls > 1) return true;
            if (failure === 'exception') throw new Error('backend unavailable');
            return false;
        } });
        const { context, containers, mineButton, mineEntryMessages } = setup;
        await context.mineEntryAtIndex(0, 'word', containers[0]);
        assert.equal(mineButton().disabled, false);
        assert.equal(mineButton(0, 'sentence').disabled, false);
        await context.mineEntryAtIndex(0, 'word', containers[0]);
        assert.equal(mineEntryMessages.length, 2);
        assert.equal(mineButton().disabled, true);
    });
}

test('mining guard restores retryable buttons when the backend and duplicate lookup are unavailable', async () => {
    let offline = false;
    const setup = miningPopup({
        duplicateStates: { word: true, sentence: false },
        mine: () => !offline,
    });
    const { context, containers, mineButton, mineEntryMessages } = setup;
    await context.refreshAnkiDuplicateStates(0, containers[0]);
    await context.mineEntryAtIndex(0, 'sentence', containers[0]);
    offline = true;
    setup.setDuplicateStates({});

    await context.mineEntryAtIndex(0, 'word', containers[0]);

    assert.equal(mineButton().disabled, false);
    assert.match(mineButton().style.properties.get('--button-icon-url'), /check_box\.svg/);
    assert.equal(mineButton(0, 'sentence').disabled, true);
    offline = false;
    setup.setDuplicateStates({ word: true, sentence: true });
    await context.mineEntryAtIndex(0, 'word', containers[0]);
    assert.equal(mineEntryMessages.length, 3);
    assert.equal(mineButton().disabled, true);
});

test('mining guard shows success before the delayed AnkiDroid duplicate check', async () => {
    const setup = miningPopup();
    const { context, containers, mineButton } = setup;
    context.window.useAnkiConnect = false;
    const timers = [];
    context.setTimeout = callback => { timers.push(callback); };
    await context.mineEntryAtIndex(0, 'word', containers[0]);
    assert.equal(mineButton().disabled, true);
    assert.match(mineButton().style.properties.get('--button-icon-url'), /check_box\.svg/);
    assert.equal(timers.length, 1);
    await timers[0]();
    assert.equal(mineButton().disabled, true);
    assert.equal(mineButton(0, 'sentence').disabled, false);
});

test('mining guard keeps successful buttons through history and ignores glossary or audio changes', async () => {
    const setup = miningPopup();
    const { context, containers, mineButton, mineEntryMessages } = setup;
    await context.mineEntryAtIndex(0, 'word', containers[0]);
    context.redirectKanji({ character: '猫', entries: [] });
    context.window.navigateBack();
    context.window.getSelection = () => ({ toString: () => 'different selection' });
    vm.runInContext("selectedDictionaries[0] = { name: 'Other' }; audioUrls[0] = 'other.mp3';", context);
    await context.mineEntryAtIndex(0, 'word', containers[0]);
    assert.equal(mineEntryMessages.length, 1);
    assert.equal(mineButton().disabled, true);
});

test('mining guard records success while its history result is detached', async () => {
    let finishMining;
    const setup = miningPopup({ mine: () => new Promise(resolve => { finishMining = resolve; }) });
    const { context, containers, mineButton } = setup;
    const mining = context.mineEntryAtIndex(0, 'word', containers[0]);
    context.redirectKanji({ character: '猫', entries: [] });
    descendants(containers[0]).forEach(node => { node.isConnected = false; });
    finishMining(true);
    await mining;
    context.window.navigateBack();
    descendants(containers[0]).forEach(node => { node.isConnected = true; });
    assert.equal(mineButton().disabled, true);
    assert.match(mineButton().style.properties.get('--button-icon-url'), /check_box\.svg/);
    assert.equal(mineButton(0, 'sentence').disabled, false);
});

test('mining guard scopes late completion to old results and allows a newly opened popup', async () => {
    let finishMining;
    const setup = miningPopup({ mine: () => new Promise(resolve => { finishMining = resolve; }) });
    const { context, mineEntryMessages, duplicateCheckMessages } = setup;
    const oldContainer = setup.containers[0];
    const mining = context.mineEntryAtIndex(0, 'word', oldContainer);
    context.window.resetPopupResults();
    descendants(oldContainer).forEach(node => { node.isConnected = false; });
    mountMiningEntries(setup, ['犬']);
    finishMining(true);
    await mining;
    assert.equal(setup.mineButton().disabled, false);
    assert.equal(duplicateCheckMessages.at(-1)['{expression}'], '猫');
    const newMining = context.mineEntryAtIndex(0, 'word', setup.containers[0]);
    finishMining(true);
    await newMining;
    assert.equal(mineEntryMessages.length, 2);
    assert.equal(setup.mineButton().disabled, true);

    const child = miningPopup();
    await child.context.mineEntryAtIndex(0, 'word', child.containers[0]);
    assert.equal(child.mineEntryMessages.length, 1);
});

for (const setting of ['allowDupes', 'preventAccidentalDuplicates']) {
    test(`mining guard does not apply when ${setting} is off`, async () => {
        const setup = miningPopup();
        const { context, containers, mineButton, mineEntryMessages } = setup;
        context.window[setting] = false;
        await context.mineEntryAtIndex(0, 'word', containers[0]);
        assert.equal(mineButton().disabled, false);
        await context.mineEntryAtIndex(0, 'word', containers[0]);
        assert.equal(mineEntryMessages.length, 2);
    });
}

test('popup language detection works with split selection policy assets', () => {
    const { context } = popupContext({
        loadJapaneseLanguageAsset: true,
        loadSelectionAssets: true,
    });

    assert.doesNotThrow(() => context.getLanguageFromText('plain English glossary', 'en'));
    assert.equal(context.getLanguageFromText('plain English glossary', 'en'), 'en');
    assert.equal(context.getLanguageFromText('猫 glossary', 'en'), 'ja');
});

test('popup language detection does not depend on the selection object', () => {
    const { context } = popupContext({ loadJapaneseLanguageAsset: true });
    delete context.window.hoshiSelection;

    assert.equal(context.getLanguageFromText('猫 glossary', 'en'), 'ja');
});

test('popup renders each deinflection trace candidate as its own tag row', () => {
    const { context } = popupContext();

    const tags = context.createTags({
        expression: '食べる',
        reading: 'たべる',
        deinflectionTraceRows: [
            [
                { name: 'polite', description: 'Polite form' },
                { name: 'past', description: 'Past tense' },
            ],
            [
                { name: 'redirect', description: 'Dictionary redirect' },
            ],
        ],
        frequencies: [],
        pitches: [],
    });

    assert.ok(tags);
    const rows = tags.children.filter((node) => String(node.className).split(' ').includes('tag-row'));
    assert.equal(rows.length, 2);
    assert.deepEqual(rows[0].children.map((node) => node.textContent), ['polite', 'past']);
    assert.deepEqual(rows[1].children.map((node) => node.textContent), ['redirect']);
});

test('popup transcription entries do not render as Japanese pitch accents', () => {
    const { context } = popupContext();

    const tags = context.createTags({
        expression: 'read',
        reading: 'read',
        deinflectionTraceRows: [],
        frequencies: [],
        pitches: [
            {
                dictionary: 'English',
                pitches: [],
                transcriptions: ['/riːd/', '/rɛd/'],
            },
        ],
    });
    const nodes = descendants(tags);

    assert.ok(tags);
    assert.equal(nodes.some((node) => String(node.className).split(' ').includes('transcription-list')), true);
    assert.equal(nodes.some((node) => String(node.className).split(' ').includes('pitch-group')), false);
    assert.equal(nodes.some((node) => node.textContent === '/riːd/'), true);
});

test('popup preserves IPA dictionary transcription delimiters', () => {
    const { context } = popupContext();

    const tags = context.createTags({
        expression: 'read',
        reading: 'read',
        deinflectionTraceRows: [],
        frequencies: [],
        pitches: [
            {
                dictionary: 'seth-oald-ipa',
                pitches: [],
                transcriptions: ['/riːd/'],
            },
        ],
    });
    const nodes = descendants(tags);

    assert.equal(nodes.some((node) => node.textContent === '/riːd/'), true);
    assert.equal(nodes.some((node) => node.textContent === '//riːd//'), false);
});

function popupTermNavigator(entryCount = 3) {
    const { context, document } = popupContext();
    const entries = [];
    const scrollTargets = [];
    let scrollTop = 0;
    const navigator = context.window.createPopupTermNavigator({
        entryCount: () => entryCount,
        entries: () => entries,
        scrollTop: () => scrollTop,
        scrollTo: (entry) => {
            scrollTop = entry.top;
            scrollTargets.push(entry.top);
        },
    });
    return {
        entries,
        context,
        document,
        navigator,
        scrollTargets,
        setScrollTop(value) { scrollTop = value; },
    };
}

test('popup term navigation moves between rendered entry headers without wrapping', () => {
    const setup = popupTermNavigator();
    setup.entries.push(
        { index: 0, top: 0 },
        { index: 1, top: 120 },
        { index: 2, top: 300 },
    );

    setup.navigator.navigate('next');
    setup.navigator.navigate('next');
    setup.navigator.navigate('next');
    setup.navigator.navigate('previous');

    assert.deepEqual(setup.scrollTargets, [120, 300, 120]);
});

test('popup previous term first returns to the current entry header after manual scrolling', () => {
    const setup = popupTermNavigator();
    setup.entries.push(
        { index: 0, top: 0 },
        { index: 1, top: 120 },
        { index: 2, top: 300 },
    );
    setup.setScrollTop(180);

    setup.navigator.navigate('previous');
    setup.navigator.navigate('previous');

    assert.deepEqual(setup.scrollTargets, [120, 0]);
});

test('popup term navigation queues repeated moves until the target entry renders', () => {
    const setup = popupTermNavigator();
    setup.entries.push({ index: 0, top: 0 });

    setup.navigator.navigate('next');
    setup.navigator.navigate('next');
    setup.entries.push({ index: 1, top: 120 });
    setup.navigator.entryRendered();
    setup.entries.push({ index: 2, top: 300 });
    setup.navigator.entryRendered();

    assert.deepEqual(setup.scrollTargets, [300]);
});

test('a delayed programmatic scroll does not cancel a newer pending term move', () => {
    const setup = popupTermNavigator();
    setup.entries.push(
        { index: 0, top: 0 },
        { index: 1, top: 120 },
    );
    setup.context.window.installPopupTermNavigationInput(setup.navigator, setup.document);

    setup.navigator.navigate('next');
    setup.navigator.navigate('next');
    setup.document.dispatch('scroll', {});
    setup.entries.push({ index: 2, top: 300 });
    setup.navigator.entryRendered();

    assert.deepEqual(setup.scrollTargets, [120, 300]);
});

test('manual scrolling and reset cancel pending popup term navigation', () => {
    const setup = popupTermNavigator();
    setup.entries.push({ index: 0, top: 0 });
    setup.context.window.installPopupTermNavigationInput(setup.navigator, setup.document);

    setup.navigator.navigate('next');
    setup.document.dispatch('pointerdown', {});
    setup.entries.push({ index: 1, top: 120 });
    setup.navigator.entryRendered();
    setup.setScrollTop(120);
    setup.navigator.navigate('next');
    setup.navigator.reset();
    setup.entries.push({ index: 2, top: 300 });
    setup.navigator.entryRendered();

    assert.deepEqual(setup.scrollTargets, []);
});

test('popup builds Yomitan-compatible phonetic transcriptions Anki HTML', () => {
    const { context } = popupContext();

    const html = context.constructPhoneticTranscriptionsHtml([
        {
            dictionary: 'seth-oald-ipa',
            pitches: [],
            transcriptions: ['/riːd/', '/rɛd/'],
        },
    ]);

    assert.equal(
        html,
        '<ul><li class="pronunciation" data-pronunciation-type="phonetic-transcription">/riːd/</li><li class="pronunciation" data-pronunciation-type="phonetic-transcription">/rɛd/</li></ul>',
    );
});

test('mining, duplicate checks and show notes share escaped ruby and preserve plain furigana', async () => {
    const { context, mineEntryMessages, showNotesMessages } = popupContext();
    for (const [expression, reading, ruby, plain] of [
        ['食べ物', 'たべもの', '<ruby>食<rt>た</rt></ruby>べ<ruby>物<rt>もの</rt></ruby>', '食[た]べ 物[もの]'],
        ['食べる', 'たべる', '<ruby>食<rt>た</rt></ruby>べる', '食[た]べる '],
        ['<猫&>', '', '&lt;猫&amp;&gt;', '<猫&> '],
        ['<猫&>', '<ね&こ>', '<ruby>&lt;猫&amp;&gt;<rt>&lt;ね&amp;こ&gt;</rt></ruby>', '<猫&>[<ね&こ>]'],
    ]) {
        const entry = { expression, reading, glossaries: [] };
        context.window.lookupEntries = [entry];
        await context.mineEntry(expression, reading, [], [], [], expression, 0, '', 'word');
        const payload = mineEntryMessages.at(-1).payload;
        assert.equal(payload.furigana, ruby);
        assert.equal(payload.furiganaPlain, plain);
        await context.showNotesAtIndex(0, 'word');
        for (const values of [context.duplicateValuesForEntry(entry, 0), showNotesMessages.at(-1).values]) {
            assert.equal(values['{furigana}'], ruby);
            assert.equal(values['{furigana-plain}'], plain);
        }
    }
});

test('only the chosen format can request default audio for an unselected dictionary', async () => {
    const requested = [];
    const { context, mineEntryMessages } = popupContext({
        fetchImpl: async url => {
            requested.push(url);
            return { json: async () => ({ type: 'audioSourceList', audioSources: [{ url: 'cat.mp3' }] }) };
        },
    });
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', glossaries: [] }];
    context.window.audioSources = [{ name: 'Local', url: 'local://audio' }];
    context.window.ankiFormats = [{ id: 'text' }, { id: 'glossary', glossaryFallbackNeedsAudio: true }];
    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'text');
    assert.equal(requested.length, 0);
    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, 'selected text', 'glossary');
    assert.equal(requested.length, 1);
    assert.equal(mineEntryMessages.at(-1).payload.audio, 'cat.mp3');
});

test('a real selection skips fallback term details and audio resolution', async () => {
    const requested = [];
    const { context, mineEntryMessages } = popupContext({
        fetchImpl: async (url) => {
            requested.push(url);
            return { json: async () => ({ type: 'audioSourceList', audioSources: [{ url: 'cat.mp3' }] }) };
        },
    });
    const entry = {
        expression: '猫', reading: 'ねこ', glossaries: [], frequencies: [], rules: [],
        pitches: [{ dictionary: 'IPA', pitches: [], transcriptions: ['/neko/'] }],
    };
    context.window.lookupEntries = [entry];
    context.window.selectionPreview = 'TermDetails';
    const preview = JSON.parse(context.duplicateValuesForEntry(entry, 0).selectionDetails);
    assert.match(preview.phoneticTranscriptions, /neko/);
    context.window.hoshiSelection = { selection: { text: 'chosen' } };
    assert.equal(context.duplicateValuesForEntry(entry, 0).selectionDetails, undefined);

    context.window.selectionPreview = 'None';
    context.window.audioSources = [{ name: 'Local', url: 'local://audio' }];
    context.window.ankiFormats = [
        { id: 'word', selectionFallbackNeedsAudio: true },
        { id: 'glossary', glossaryFallbackNeedsAudio: true },
        { id: 'always', needsAudio: true },
    ];
    vm.runInContext("selectedDictionaries[0] = { name: 'Included' };", context);
    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'glossary');
    assert.equal(requested.length, 0);
    vm.runInContext("delete selectedDictionaries[0];", context);
    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, 'chosen', 'word');
    assert.equal(requested.length, 0);
    assert.equal(mineEntryMessages.at(-1).payload.popupSelectionText, 'chosen');
    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'word');
    assert.equal(requested.length, 1);
    assert.equal(mineEntryMessages.at(-1).payload.audio, 'cat.mp3');
});

test('mineEntry posts phonetic transcriptions for Anki handlebar rendering', async () => {
    const { context, mineEntryMessages } = popupContext();
    context.window.lookupEntries = [{ glossaries: [] }];

    await context.mineEntry(
        'read',
        'read',
        [],
        [{ dictionary: 'seth-oald-ipa', pitches: [], transcriptions: ['/riːd/'] }],
        [],
        'read',
        0,
        'read',
        'format-a',
    );

    assert.equal(mineEntryMessages.length, 1);
    assert.equal(mineEntryMessages[0].formatId, 'format-a');
    assert.equal(
        mineEntryMessages[0].payload.phoneticTranscriptions,
        '<ul><li class="pronunciation" data-pronunciation-type="phonetic-transcription">/riːd/</li></ul>',
    );
});

test('show-notes and duplicate payloads use stable format ids and handlebar values', async () => {
    const { context, showNotesMessages } = popupContext();
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', matched: '猫' }];

    const values = context.duplicateValuesForEntry(context.window.lookupEntries[0]);
    const shown = await context.showNotesAtIndex(0, 'format-cat');

    assert.equal(values['{expression}'], '猫');
    assert.equal(values['{reading}'], 'ねこ');
    assert.equal(context.duplicateStateForFormat({ 'format-cat': true }, 'format-cat'), true);
    assert.equal(context.duplicateStateForFormat({}, 'deleted-format'), null);
    assert.equal(shown, true);
    assert.deepEqual(JSON.parse(JSON.stringify(showNotesMessages[0])), {
        formatId: 'format-cat',
        values: JSON.parse(JSON.stringify(values)),
    });
});

test('pitch graph handlebars receive deduplicated SVGs and first graph selection', () => {
    const { context } = popupContext();
    context.window.deduplicatePitchAccents = true;
    const pitches = [
        { dictionary: 'A', pitches: [{ position: 0 }, { position: 2 }] },
        { dictionary: 'B', pitches: [{ position: 2 }, { position: 1 }] },
    ];

    const all = context.constructPitchAccentGraphsHtml(pitches, 'ねこ');
    const first = context.constructPitchAccentGraphsHtml(pitches, 'ねこ', true);

    assert.equal((all.match(/<svg/g) || []).length, 3);
    assert.equal((first.match(/<svg/g) || []).length, 1);
    assert.match(first, /data-downstep="0"/);
    assert.match(all, /stroke-dasharray:5 5/);
});

test('pitch graph output keeps duplicates when disabled and omits list for one graph', () => {
    const { context } = popupContext();
    context.window.deduplicatePitchAccents = false;

    const multiple = context.constructPitchAccentGraphsHtml([
        { pitches: [{ position: 1 }] },
        { pitches: [{ position: 1 }] },
    ], 'ねこ');
    const single = context.constructPitchAccentGraphsHtml([{ pitches: [{ position: 1 }] }], 'ねこ');

    assert.equal((multiple.match(/<svg/g) || []).length, 2);
    assert.match(multiple, /^<ol>/);
    assert.match(single, /^<svg/);
    assert.doesNotMatch(single, /<ol>/);
});

test('complete pitch renders string patterns with 1-based nasal and devoice mora markers', () => {
    const { context } = popupContext();
    const group = context.createPitchGroup({
        dictionary: 'Accent',
        pitches: [{ position: 'LHL', nasal: [1], devoice: [2] }],
    }, 'ねこ');
    const morae = descendants(group).filter((node) => node.className === 'pronunciation-mora');

    assert.equal(morae.length, 2);
    assert.equal(morae[0].dataset.pitch, 'low');
    assert.equal(morae[0].dataset.nasal, 'true');
    assert.equal(morae[1].dataset.pitch, 'high');
    assert.equal(morae[1].dataset.devoice, 'true');
    assert.match(context.constructPitchPositionHtml([{ pitches: [{ position: 'LHL' }] }]), />2</);
});

test('nasal pitch renders the base kana for voiced and semi-voiced morae', () => {
    const { context } = popupContext();
    const cases = [
        { reading: 'かぎ', nasalPosition: 2, expected: 'き' },
        { reading: 'ぱく', nasalPosition: 1, expected: 'は' },
    ];

    for (const { reading, nasalPosition, expected } of cases) {
        const group = context.createPitchGroup({
            dictionary: 'NHK+',
            pitches: [{ position: 'LHL', nasal: [nasalPosition], devoice: [] }],
        }, reading);
        const nasalMora = descendants(group)
            .filter((node) => node.className === 'pronunciation-mora')
            .find((node) => node.dataset.nasal === 'true');
        const characterGroup = descendants(nasalMora)
            .find((node) => node.className === 'pronunciation-character-group');

        assert.equal(characterGroup.children[0].textContent, expected);
    }
});

test('nasal pitch keeps the small kana tail outside the marked character group', () => {
    const { context } = popupContext();
    const group = context.createPitchGroup({
        dictionary: 'NHK+',
        pitches: [{ position: 'HLL', nasal: [1], devoice: [] }],
    }, 'ぎゃく');
    const nasalMora = descendants(group)
        .filter((node) => node.className === 'pronunciation-mora')
        .find((node) => node.dataset.nasal === 'true');
    const characterGroup = descendants(nasalMora)
        .find((node) => node.className === 'pronunciation-character-group');

    assert.equal(characterGroup.children[0].textContent, 'き');
    assert.equal(nasalMora.children[1].textContent, 'ゃ');
});

test('kanji touch redirect renders in place and suppresses its duplicate click', async () => {
    const result = {
        character: '星',
        entries: [{ dictName: 'KANJIDIC', onyomi: 'セイ', kunyomi: 'ほし', meanings: ['star'] }],
    };
    const setup = popupContext({ kanjiResult: result });
    setup.context.window.replacePopupResults(0, [], null, null, false, 'term-result');
    const container = new FakeContainer();
    const target = new FakeElement(['.kanji-char']);
    target.textContent = '星';
    setup.context.installPopupTapHandlers(container);

    container.dispatch('touchstart', touchEvent(target, 20, 30));
    container.dispatch('touchend', touchEvent(target, 20, 30, true));
    const duplicateClick = clickEvent(target, 20, 30);
    container.dispatch('click', duplicateClick);
    await Promise.resolve();

    assert.deepEqual(setup.kanjiRedirectMessages, ['星']);
    assert.deepEqual(setup.kanjiRedirectCommittedMessages, ['term-result']);
    assert.equal(duplicateClick.defaultPrevented, true);
    assert.equal(setup.selectTextCalls.length, 0);
    assert.equal(setup.entriesContainer.children[0].className, 'entry kanji-entry');

    setup.context.window.navigateBack();
    assert.equal(setup.entriesContainer.children.length, 0);
    setup.context.window.navigateForward();
    assert.equal(setup.entriesContainer.children[0].className, 'entry kanji-entry');
});

test('entering a kanji page positions it before the first navigation and preserves that move', () => {
    const { context, document } = popupContext();
    const frames = [];
    context.requestAnimationFrame = callback => frames.push(callback);
    const root = document.scrollingElement;
    root.scrollTop = 180;
    context.redirectKanji({ character: '星', entries: [{ dictName: 'First', meanings: ['star'] }] });
    assert.equal(root.scrollTop, 0);
    root.scrollTop = 130;
    frames.splice(0).forEach(callback => callback());
    assert.equal(root.scrollTop, 130);

    context.window.navigateBack();
    frames.splice(0).forEach(callback => callback());
    assert.equal(root.scrollTop, 180);
    context.window.navigateForward();
    assert.equal(root.scrollTop, 130);
    root.scrollTop = 0;
    frames.splice(0).forEach(callback => callback());
    assert.equal(root.scrollTop, 0);
});

test('kanji history resumes entries that were still loading when redirect started', async () => {
    let resolveSecondEntry;
    const secondEntry = new Promise((resolve) => { resolveSecondEntry = resolve; });
    const entries = [
        { expression: '星空', reading: 'ほしぞら', glossaries: [] },
        { expression: '星', reading: 'ほし', glossaries: [] },
    ];
    const setup = popupContext({
        kanjiResult: {
            character: '星',
            entries: [{ dictName: 'KANJIDIC', onyomi: 'セイ', kunyomi: 'ほし', meanings: ['star'] }],
        },
        getEntry(index) {
            return index === 0 ? entries[0] : secondEntry;
        },
    });
    setup.context.window.entryCount = entries.length;
    setup.context.window.renderPopup();
    await flushAsyncWork();
    assert.equal(setup.entriesContainer.children.filter((node) => node.dataset?.entryIndex !== undefined).length, 1);

    const target = new FakeElement(['.kanji-char']);
    target.textContent = '星';
    setup.context.handlePopupTap(target, 10, 10);
    await flushAsyncWork();
    setup.context.window.navigateBack();
    resolveSecondEntry(entries[1]);
    await flushAsyncWork(16);

    assert.equal(setup.entriesContainer.children.filter((node) => node.dataset?.entryIndex !== undefined).length, 2);
});

test('a hosted popup keeps its first glossary in place while deferring the remaining glossary', async () => {
    const { context, entriesContainer } = popupContext();
    const entry = {
        expression: '猫',
        reading: '',
        glossaries: [
            { dictionary: 'First', content: 'cat' },
            { dictionary: 'Second', content: 'feline' },
        ],
    };
    const glossaries = () => entriesContainer.children[0].children.filter(node => node.className === 'glossary-group');

    context.window.replacePopupResults(1, [entry], null, null, true);
    await flushAsyncWork();

    const [first] = glossaries();
    assert.equal(glossaries().length, 1);
    first.open = false;

    context.window.hoshiPopupRevealed();
    await flushAsyncWork();

    assert.equal(glossaries().length, 2);
    assert.equal(glossaries()[0], first);
    assert.equal(first.open, false);
});

test('going back from a kanji redirect resumes a partially rendered entry', async () => {
    const { context, entriesContainer } = popupContext();
    context.window.replacePopupResults(1, [{
        expression: '猫',
        reading: '',
        glossaries: [
            { dictionary: 'First', content: 'cat' },
            { dictionary: 'Second', content: 'feline' },
        ],
    }], null, null, true);
    await flushAsyncWork();

    const entry = entriesContainer.children[0];
    const glossaries = () => entry.children.filter(node => node.className === 'glossary-group');
    const [first] = glossaries();
    assert.equal(glossaries().length, 1);
    context.redirectKanji({ character: '猫', entries: [] });
    context.window.navigateBack();
    await flushAsyncWork();

    assert.equal(entriesContainer.children[0], entry);
    assert.equal(glossaries().length, 2);
    assert.equal(glossaries()[0], first);
});

test('term redirect history never resumes old DOM from the replacement host result set', async () => {
    let resolveOldSecondEntry;
    const oldSecondEntry = new Promise((resolve) => { resolveOldSecondEntry = resolve; });
    const oldEntries = [
        { expression: '古い一', reading: '', glossaries: [] },
        { expression: '古い二', reading: '', glossaries: [] },
    ];
    const newEntries = [
        { expression: '新しい一', reading: '', glossaries: [] },
        { expression: '新しい二', reading: '', glossaries: [] },
    ];
    let hostEntries = oldEntries;
    const setup = popupContext({
        getEntry(index) {
            if (hostEntries === oldEntries && index === 1) return oldSecondEntry;
            return hostEntries[index];
        },
    });
    setup.context.window.entryCount = oldEntries.length;
    setup.context.window.renderPopup();
    await flushAsyncWork();
    assert.equal(setup.entriesContainer.children.filter((node) => node.dataset?.entryIndex !== undefined).length, 1);

    hostEntries = newEntries;
    setup.context.redirect(newEntries.length);
    await flushAsyncWork(16);
    setup.context.window.navigateBack();
    await flushAsyncWork(16);

    assert.equal(setup.entriesContainer.children.filter((node) => node.dataset?.entryIndex !== undefined).length, 1);
    resolveOldSecondEntry(oldEntries[1]);
    await flushAsyncWork();
    assert.equal(setup.entriesContainer.children.filter((node) => node.dataset?.entryIndex !== undefined).length, 1);
});

test('a delayed source redirect keeps the previous entries together and seeds the new first entry', async () => {
    const entry = (expression, glossaries = []) => ({ expression, reading: '', matched: expression, glossaries });
    const previous = [entry('古い一', [{ dictionary: 'Fixture', content: 'first' }]), entry('古い二')];
    const next = [entry('新しい一'), entry('新しい二')];
    let activeResultKey = 'initial';
    let finishLookup;
    const entryRequests = [];
    const setup = popupContext({
        lookupRedirect: (query, resultKey) => {
            assert.equal(query, '新しい一');
            assert.equal(resultKey, 'initial');
            return new Promise(resolve => { finishLookup = resolve; });
        },
        commitLookupRedirect: resultKey => {
            assert.equal(resultKey, 'redirect-1');
            activeResultKey = resultKey;
        },
        getEntry: (index, resultKey) => {
            entryRequests.push([resultKey, index]);
            if (resultKey !== activeResultKey) return null;
            return (resultKey === 'initial' ? previous : next)[index];
        },
    });
    const { context, searchTextContainer: source } = setup;
    context.window.replacePopupResults(2, [previous[0]], '新しい一', null, true, 'initial');
    await flushAsyncWork();
    const redirect = source.onclick({ target: source.children[0], stopPropagation() {} });
    context.window.hoshiPopupRevealed();
    await flushAsyncWork(16);
    assert.deepEqual(entryRequests, [['initial', 1]]);

    finishLookup({ resultKey: 'redirect-1', count: 2, firstEntry: next[0] });
    await redirect;
    await flushAsyncWork(16);
    assert.deepEqual(Array.from(context.window.lookupEntries, entry => entry.expression), ['新しい一', '新しい二']);
    assert.deepEqual(entryRequests, [['initial', 1], ['redirect-1', 1]]);

    context.window.navigateBack();
    await flushAsyncWork(16);
    assert.deepEqual(Array.from(context.window.lookupEntries, entry => entry.expression), ['古い一', '古い二']);
    context.window.navigateForward();
    assert.deepEqual(Array.from(context.window.lookupEntries, entry => entry.expression), ['新しい一', '新しい二']);
    assert.deepEqual(entryRequests, [['initial', 1], ['redirect-1', 1]]);
});

test('only the latest Kanji response may replace popup state or commit native history', async () => {
    const resolvers = new Map();
    const setup = popupContext({
        kanjiResult(kanji) {
            return new Promise((resolve) => resolvers.set(kanji, resolve));
        },
    });
    const star = new FakeElement(['.kanji-char']);
    star.textContent = '星';
    const sun = new FakeElement(['.kanji-char']);
    sun.textContent = '日';

    setup.context.handlePopupTap(star, 10, 10);
    setup.context.handlePopupTap(sun, 10, 10);
    resolvers.get('日')({
        character: '日',
        entries: [{ dictName: 'KANJIDIC', onyomi: 'ニチ', kunyomi: 'ひ', meanings: ['sun'] }],
    });
    await flushAsyncWork();
    resolvers.get('星')({
        character: '星',
        entries: [{ dictName: 'KANJIDIC', onyomi: 'セイ', kunyomi: 'ほし', meanings: ['star'] }],
    });
    await flushAsyncWork();

    const renderedCharacter = descendants(setup.entriesContainer.children[0])
        .find((node) => node.className === 'kanji')?.textContent;
    assert.equal(renderedCharacter, '日');
    assert.equal(setup.kanjiRedirectCommittedMessages.length, 1);

    const late = new FakeElement(['.kanji-char']);
    late.textContent = '月';
    setup.context.handlePopupTap(late, 10, 10);
    setup.context.window.replacePopupResults(0, []);
    resolvers.get('月')({
        character: '月',
        entries: [{ dictName: 'KANJIDIC', onyomi: 'ゲツ', kunyomi: 'つき', meanings: ['moon'] }],
    });
    await flushAsyncWork();

    assert.equal(setup.entriesContainer.children.length, 0);
    assert.equal(setup.kanjiRedirectCommittedMessages.length, 1);
});

for (const path of ['images/glyph.svg', 'images/illustration.png']) {
    test(`AnkiDroid exports dictionary media without an embed setting: ${path}`, () => {
        const { context } = popupContext();
        vm.runInNewContext('currentDictionaryMedia = new Map()', context);
        const node = context.createDefinitionImage({path, width: 24, height: 16, data: {alt: 'Illustration'}}, 'Dictionary', true);
        const image = node.children[0].children.at(-1);
        assert.equal(image.tagName, 'IMG');
        assert.equal(image.src, `hoshi_dict_0.${path.split('.').pop()}`);
        assert.equal(image.alt, 'Illustration');
        const media = vm.runInNewContext('Array.from(currentDictionaryMedia.values())', context);
        assert.equal(media.length, 1);
        assert.equal(media[0].dictionary, 'Dictionary');
        assert.equal(media[0].path, path);
        assert.equal(media[0].filename, image.src);
    });
}

test('Yomitan sources skip an empty primary and share the chosen fallback with mining', async () => {
    const requestedTargets = [];
    const { context, playWordAudioMessages, mineEntryMessages } = popupContext({
        fetchImpl: async (requestUrl) => {
            const target = new URL(decodeURIComponent(requestUrl.split('url=')[1]));
            requestedTargets.push(target.hostname);
            const audioSources = target.hostname === 'jpod101' ? [] : [
                { name: '', url: `https://example.com/${target.hostname}.mp3` },
            ];
            return { json: async () => ({ type: 'audioSourceList', audioSources }) };
        },
    });
    context.window.audioSources = [
        { name: 'JapanesePod101', url: 'hoshi-builtin-audio-source://jpod101/?term={term}&reading={reading}' },
        { name: 'LanguagePod101', url: 'hoshi-builtin-audio-source://language-pod-101/?term={term}&reading={reading}' },
        { name: 'Jisho', url: 'hoshi-builtin-audio-source://jisho/?term={term}&reading={reading}' },
    ];
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', glossaries: [] }];
    await context.playEntryAudio(0);
    assert.equal(playWordAudioMessages.at(-1).url, 'https://example.com/language-pod-101.mp3');
    assert.deepEqual(requestedTargets, ['jpod101', 'language-pod-101']);
    assert.deepEqual([...(await context.getAudioMenu(0)).names], ['LanguagePod101', 'Jisho']);
    await context.playEntryAudio(0, 1);
    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'format-a');
    assert.equal(mineEntryMessages.at(-1).payload.audio, 'https://example.com/jisho.mp3');
    assert.deepEqual(requestedTargets, ['jpod101', 'language-pod-101', 'jisho']);
});

for (const primary of ['local://audio', 'hoshi-builtin-audio-source://jpod101/']) {
    for (const action of ['play', 'mine']) {
        test(`default ${action} stops after ${primary} without requesting later slow sources`, async () => {
            const requested = [];
            const { context, playWordAudioMessages, mineEntryMessages } = popupContext({
                fetchImpl: async (url) => {
                    const target = decodeURIComponent(url.split('url=')[1]);
                    requested.push(target);
                    if (target !== primary) return new Promise(() => {});
                    return { json: async () => ({ type: 'audioSourceList', audioSources: [{ url: 'first.mp3' }] }) };
                },
            });
            context.window.audioSources = [
                { name: 'Primary', url: primary },
                { name: 'LanguagePod101', url: 'hoshi-builtin-audio-source://language-pod-101/' },
                { name: 'Jisho', url: 'hoshi-builtin-audio-source://jisho/' },
            ];
            context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', glossaries: [] }];
            context.window.ankiFormats = [{ id: 'format-a', needsAudio: true }];
            const pending = action === 'play' ? context.playEntryAudio(0)
                : context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'format-a');
            await flushAsyncWork();
            assert.equal(action === 'play' ? playWordAudioMessages.at(-1)?.url : mineEntryMessages.at(-1)?.payload.audio, 'first.mp3');
            assert.deepEqual(requested, [primary]);
            await pending;
        });
    }
}

test('default playback reuses local candidates while the full menu waits for a remote source', async () => {
    const requested = [];
    let finishRemote;
    const { context, playWordAudioMessages } = popupContext({
        fetchImpl: async (url) => {
            const target = decodeURIComponent(url.split('url=')[1]);
            requested.push(target);
            const response = (audioUrl) => ({ json: async () => ({ type: 'audioSourceList', audioSources: [{ url: audioUrl }] }) });
            if (target.startsWith('local://')) return response('local.opus');
            return new Promise(resolve => { finishRemote = () => resolve(response('remote.mp3')); });
        },
    });
    context.window.audioSources = [{ name: 'Local', url: 'local://audio' }, { name: 'Remote', url: 'https://remote.example/audio' }];
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];
    const menu = context.getAudioMenu(0);
    await flushAsyncWork();
    const playback = context.playEntryAudio(0);
    await flushAsyncWork();
    assert.equal(playWordAudioMessages.at(-1)?.url, 'local.opus');
    finishRemote();
    await playback;
    assert.deepEqual([...(await menu).names], ['Local', 'Remote']);
    assert.deepEqual(requested, ['local://audio', 'https://remote.example/audio']);
});

test('audio menu appears immediately and lets a faster later source play before earlier sources finish', async () => {
    const responses = new Map();
    const { context, body, playWordAudioMessages, mineEntryMessages } = popupContext({
        fetchImpl: (url) => new Promise(resolve => {
            const target = decodeURIComponent(url.split('url=')[1]);
            responses.set(target, audioSources => resolve({ json: async () => ({ type: 'audioSourceList', audioSources }) }));
        }),
    });
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', glossaries: [] }];
    context.window.audioSources = [{ name: 'Slow', url: 'slow://' }, { name: 'Fast', url: 'fast://' }];
    context.window.audioLoadingText = '加载中…';
    const pending = context.showAudioCandidateMenu(0, new FakeElement());
    const menu = body.children.find(child => child.className === 'audio-candidate-menu');
    assert.ok(menu, 'menu must exist before any request finishes');
    assert.match(menu.children[0].children[0].textContent, /加载中/);
    assert.equal(responses.size, 2, 'menu sources load concurrently');
    responses.get('fast://')([{ url: 'fast.mp3' }]);
    await flushAsyncWork();
    const fastButton = menu.children[1].children[0];
    assert.equal(fastButton.textContent, 'Fast');
    assert.equal(fastButton.disabled, false);
    fastButton.dispatch('click', { preventDefault() {}, stopPropagation() {} });
    await flushAsyncWork();
    assert.equal(playWordAudioMessages.at(-1)?.url, 'fast.mp3');
    await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'format-a');
    assert.equal(mineEntryMessages.at(-1)?.payload.audio, 'fast.mp3');
    responses.get('slow://')([{ url: 'slow.mp3' }]);
    await pending;
    assert.equal(body.children.some(child => child.className === 'audio-candidate-menu'), false, 'late results must not reopen a dismissed menu');
});

test('incremental audio menu preserves source order and existing buttons as other results arrive', async () => {
    const responses = new Map();
    const { context, body } = popupContext({
        fetchImpl: (url) => new Promise(resolve => responses.set(decodeURIComponent(url.split('url=')[1]),
            audioSources => resolve({ json: async () => ({ type: 'audioSourceList', audioSources }) }))),
    });
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];
    context.window.audioSources = [{ name: 'First', url: 'first://' }, { name: 'Second', url: 'second://' }];
    const pending = context.showAudioCandidateMenu(0, new FakeElement());
    assert.equal(responses.size, 2);
    responses.get('second://')([{ url: 'second.mp3' }]);
    await flushAsyncWork();
    const menu = body.children.find(child => child.className === 'audio-candidate-menu');
    const second = menu.children[1].children[0];
    responses.get('first://')([{ url: 'first.mp3' }]);
    await pending;
    assert.deepEqual(menu.children.map(group => group.children[0].textContent), ['First', 'Second']);
    assert.equal(menu.children[1].children[0], second, 'do not replace a button the user may be pressing');
});

test('closing or resetting a loading audio menu prevents late results from changing a new menu', async () => {
    let finishOld;
    let count = 0;
    const { context, body } = popupContext({
        fetchImpl: async () => {
            count++;
            if (count === 1) return new Promise(resolve => { finishOld = () => resolve({ json: async () => ({ type: 'audioSourceList', audioSources: [{ url: 'old.mp3' }] }) }); });
            return { json: async () => ({ type: 'audioSourceList', audioSources: [] }) };
        },
    });
    context.window.audioSources = [{ name: 'Remote', url: 'remote://' }];
    context.window.lookupEntries = [{ expression: '旧', reading: 'きゅう' }];
    const old = context.showAudioCandidateMenu(0, new FakeElement());
    context.window.resetPopupResults();
    context.window.lookupEntries = [{ expression: '新', reading: 'しん' }];
    await context.showAudioCandidateMenu(0, new FakeElement());
    const current = body.children.find(child => child.className === 'audio-candidate-menu');
    finishOld();
    await old;
    assert.deepEqual(body.children.filter(child => child.className === 'audio-candidate-menu'), [current]);
    assert.equal(current.children[0].textContent, 'No audio found');
    assert.equal(current.children[0].disabled, true);
});

for (const action of ['play', 'mine']) {
    test(`pending default ${action} preserves a newer explicit menu selection`, async () => {
        let finishSlow;
        const { context, body, playWordAudioMessages, mineEntryMessages } = popupContext({
            fetchImpl: async (url) => {
                const response = audioUrl => ({ json: async () => ({ type: 'audioSourceList', audioSources: [{ url: audioUrl }] }) });
                if (decodeURIComponent(url.split('url=')[1]) === 'slow://') return new Promise(resolve => { finishSlow = () => resolve(response('slow.mp3')); });
                return response('fast.mp3');
            },
        });
        context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', glossaries: [] }];
        context.window.audioSources = [{ name: 'Slow', url: 'slow://' }, { name: 'Fast', url: 'fast://' }];
        context.window.ankiFormats = [{ id: 'format-a', needsAudio: true }];
        const pending = action === 'play' ? context.playEntryAudio(0)
            : context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'format-a');
        const menuTask = context.showAudioCandidateMenu(0, new FakeElement());
        await flushAsyncWork();
        const menu = body.children.find(child => child.className === 'audio-candidate-menu');
        menu.children[1].children[0].dispatch('click', { preventDefault() {}, stopPropagation() {} });
        finishSlow();
        await Promise.all([pending, menuTask]);
        assert.deepEqual(playWordAudioMessages.map(message => message.url), ['fast.mp3']);
        if (action === 'play') await context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'format-a');
        assert.equal(mineEntryMessages.at(-1).payload.audio, 'fast.mp3');
    });
}

test('default mining completion does not cancel concurrent requested playback', async () => {
    let finish;
    const { context, playWordAudioMessages, mineEntryMessages } = popupContext({
        fetchImpl: () => new Promise(resolve => { finish = () => resolve({ json: async () => ({ type: 'audioSourceList', audioSources: [{ url: 'audio.mp3' }] }) }); }),
    });
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ', glossaries: [] }];
    context.window.audioSources = [{ name: 'Remote', url: 'remote://' }];
    context.window.ankiFormats = [{ id: 'format-a', needsAudio: true }];
    const mining = context.mineEntry('猫', 'ねこ', [], [], [], '猫', 0, '', 'format-a');
    const playback = context.playEntryAudio(0);
    finish();
    await Promise.all([mining, playback]);
    assert.equal(mineEntryMessages.at(-1).payload.audio, 'audio.mp3');
    assert.deepEqual(playWordAudioMessages.map(message => message.url), ['audio.mp3']);
});

for (const zoom of [0.8, 1, 2]) {
    for (const side of ['below', 'above']) {
        test(`long audio menu stays ${side} its anchor in a short viewport at zoom ${zoom}`, async () => {
            const { context, body, document } = popupContext({ htmlZoom: String(zoom), htmlProbeWidth: 100 * zoom });
            context.window.innerWidth = 320 * zoom;
            context.window.innerHeight = 200 * zoom;
            const createElement = document.createElement.bind(document);
            document.createElement = tag => {
                const element = createElement(tag);
                Object.defineProperty(element, 'offsetHeight', { get: () => Math.min(600, parseFloat(element.style.maxHeight) || 600) });
                element.offsetWidth = 220;
                return element;
            };
            const top = side === 'below' ? 20 : 150;
            const bottom = top + 30;
            const anchor = new FakeElement();
            anchor.getBoundingClientRect = () => ({ top: top * zoom, bottom: bottom * zoom, right: 300 * zoom });
            context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];
            context.window.audioSources = [{ name: 'Slow', url: 'slow://' }];
            await context.showAudioCandidateMenu(0, anchor);
            const menu = body.children.find(child => child.className === 'audio-candidate-menu');
            const menuTop = parseFloat(menu.style.top);
            const menuBottom = menuTop + menu.offsetHeight;
            assert.ok(menuTop >= 8 && menuBottom <= 192, 'menu fits the popup viewport');
            assert.ok(side === 'below' ? menuTop >= bottom + 4 : menuBottom <= top - 4, 'menu must not cover the trigger');
            assert.equal(parseFloat(menu.style.maxHeight), 138);
        });
    }
}

test('audio menu fits a narrow zoomed viewport even when its preferred minimum width is too large', async () => {
    const zoom = 2;
    const { context, body, document } = popupContext({ htmlZoom: String(zoom), htmlProbeWidth: 100 * zoom });
    context.window.innerWidth = 320;
    context.window.innerHeight = 240;
    const createElement = document.createElement.bind(document);
    document.createElement = tag => {
        const element = createElement(tag);
        Object.defineProperty(element, 'offsetWidth', {
            get: () => Math.max(parseFloat(element.style.minWidth) || 180,
                Math.min(280, parseFloat(element.style.maxWidth) || 280)),
        });
        Object.defineProperty(element, 'offsetHeight', {
            get: () => Math.min(600, parseFloat(element.style.maxHeight) || 600),
        });
        return element;
    };
    const anchor = new FakeElement();
    anchor.getBoundingClientRect = () => ({ left: 260, right: 304, top: 20, bottom: 64 });
    context.window.lookupEntries = [{ expression: '猫', reading: 'ねこ' }];
    context.window.audioSources = [{ name: 'Remote', url: 'remote://' }];
    await context.showAudioCandidateMenu(0, anchor);

    const menu = body.children.find(child => child.className === 'audio-candidate-menu');
    const left = parseFloat(menu.style.left) * zoom;
    const right = left + menu.offsetWidth * zoom;
    const top = parseFloat(menu.style.top) * zoom;
    const bottom = top + menu.offsetHeight * zoom;
    assert.ok(left >= 8 * zoom && right <= 320 - 8 * zoom, 'menu fits horizontally with scaled margins');
    assert.ok(top >= 64 + 4 * zoom && bottom <= 240 - 8 * zoom, 'menu fits below the trigger');
});

for (const language of ['zh', 'ko']) {
    test(`${language} profile preserves glossary language detection across multiple lines`, () => {
        const { context, document } = popupContext({ loadJapaneseLanguageAsset: true });
        document.documentElement.lang = language;
        const glossary = new FakeElement();
        context.renderStructuredContent(glossary, 'English definition');
        assert.equal(glossary.getAttribute('lang'), null);
        const example = new FakeElement();
        context.renderStructuredContent(example, 'English definition\n日本語です');
        assert.equal(example.getAttribute('lang'), 'ja');
        const explicitLanguage = new FakeElement();
        context.renderStructuredContent(explicitLanguage, {
            tag: 'span', lang: language, content: 'English definition\n日本語です',
        });
        assert.equal(explicitLanguage.children[0].getAttribute('lang'), language);
    });
}
