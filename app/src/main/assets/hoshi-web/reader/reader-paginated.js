__HOSHI_READER_VIEWPORT_SCRIPT__
__HOSHI_READER_TEXT_SEMANTICS_SCRIPT__
__HOSHI_READER_DOM_TEXT_SCRIPT__
__HOSHI_READER_MEDIA_SEMANTICS_SCRIPT__

window.hoshiReader = {
  pageHeight: 0,
  pageWidth: 0,
  nativeSelectionActive: false,
  nativeSelectionScrollPosition: null,
  nativeSelectionViewportFrozen: false,
  cueWrappers: new Map(),
  cueSourceRanges: new Map(),
  cueGeometryRanges: new Map(),
  activeCueId: null,
  nodeStartOffsets: new WeakMap(),
  nodeStartRawOffsets: new WeakMap(),
  indexedTextNodes: null,
  indexedCharCount: 0,
  paginationMetrics: null,
  isVertical: function() {
    return window.getComputedStyle(document.body).writingMode === "vertical-rl";
  },
  readerCssVariable: function(name) {
    return window.getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  },
  isEInkMode: function() {
    return this.readerCssVariable('--hoshi-reader-eink-mode') === '1';
  },
  isFurigana: function(node) {
    var el = node.nodeType === Node.TEXT_NODE ? node.parentElement : node;
    return !!(el && el.closest('rt, rp'));
  },
  textSemantics: function() {
    if (!window.hoshiReaderTextSemantics) {
      throw new Error('hoshiReaderTextSemantics is required for reader text semantics');
    }
    return window.hoshiReaderTextSemantics;
  },
  normalizeText: function(text) {
    return this.textSemantics().normalizeText(text);
  },
  countChars: function(text) {
    return this.textSemantics().countChars(text);
  },
  countRawChars: function(text) {
    return this.textSemantics().countRawChars(text);
  },
  isMatchableChar: function(char) {
    return this.textSemantics().isMatchableChar(char);
  },
  domText: function() {
    if (!window.hoshiReaderDomText) {
      throw new Error('hoshiReaderDomText is required for reader DOM text normalization');
    }
    return window.hoshiReaderDomText;
  },
  textOffsetForCharCount: function(node, targetCount) {
    var text = node.textContent || '';
    var count = 0;
    var offset = 0;
    var fallbackOffset = 0;
    while (offset < text.length) {
      var char = String.fromCodePoint(text.codePointAt(offset));
      if (this.isMatchableChar(char)) {
        if (count >= targetCount) return offset;
        fallbackOffset = offset;
        count += 1;
      }
      offset += char.length;
    }
    return fallbackOffset;
  },
  notifyRestoreComplete: function() {
    this.notifyPageChanged();
    window.hoshiParagraph?.animatePage();
    if (window.HoshiReaderRestore && window.HoshiReaderRestore.postMessage) {
      window.HoshiReaderRestore.postMessage(__HOSHI_RESTORE_TOKEN_LITERAL__);
    }
    if (!window.hoshiPageTurnPreview) this.warmPaginationMetrics();
  },
  createWalker: function(rootNode) {
    var root = rootNode || document.body;
    return document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
      acceptNode: (n) => this.isFurigana(n) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT
    });
  },
  getRect: function(target) {
    var rect = target.getClientRects()[0];
    return rect || target.getBoundingClientRect();
  },
  buildNodeOffsets: function() {
    var offsets = new WeakMap();
    var rawOffsets = new WeakMap();
    var entries = [];
    // Whole-chapter scans filter in JS to avoid a native-to-JS callback per node.
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    var count = 0;
    var rawCount = 0;
    var node;
    while (node = walker.nextNode()) {
      if (this.isFurigana(node)) continue;
      offsets.set(node, count);
      rawOffsets.set(node, rawCount);
      var text = node.textContent;
      var length = this.countChars(text);
      entries.push({ node: node, text: text, count: length });
      count += length;
      rawCount += this.countRawChars(text);
    }
    this.nodeStartOffsets = offsets;
    this.nodeStartRawOffsets = rawOffsets;
    this.indexedTextNodes = entries;
    this.indexedCharCount = count;
    // Wrapping/unwrapping moves text nodes and invalidates live CSS Ranges.
    if (window.hoshiHighlights?.searchRange) window.hoshiHighlights.refreshSearchHighlight();
    this.paginationMetrics = null;
  },
  countCharsBeforeViewport: function(node, context, edge) {
    // Cached geometry already identified a straddling node. Probe only the
    // split and count the prefix once, without full-node offset and prefix arrays.
    var text = node.textContent;
    var range = document.createRange();
    var low = 0, high = text.length;
    while (low < high) {
      var mid = Math.floor((low + high) / 2);
      // DOM Range endpoints must not split a surrogate pair.
      if (mid > low && text.charCodeAt(mid) >= 0xDC00 && text.charCodeAt(mid) <= 0xDFFF &&
          text.codePointAt(mid - 1) > 0xFFFF) mid--;
      var next = mid + (text.codePointAt(mid) > 0xFFFF ? 2 : 1);
      range.setStart(node, mid);
      range.setEnd(node, next);
      var rect = this.getRect(range);
      if (rect && rect.width > 0 && rect.height > 0 && (context.vertical ? rect.bottom : rect.right) <= edge) low = next;
      else high = mid;
    }
    return this.countChars(text.slice(0, low));
  },
__HOSHI_READER_SASAYAKI_SCRIPT__
  sasayakiScrollForTarget: function(target) {
    var context = this.getScrollContext();
    if (context.pageSize <= 0 || !target) return null;
    var rect = this.getRect(target);
    if (!rect || rect.width <= 0 || rect.height <= 0) return null;
    var currentScroll = this.getPagePosition(context);
    var anchor = (context.vertical ? (rect.top + rect.bottom) / 2 : (rect.left + rect.right) / 2) + currentScroll;
    return this.alignToPage(context, anchor);
  },
  sasayakiCueTargetScroll: function(cue) {
    var cueId = typeof cue === 'string' ? cue : cue.id;
    if (!cueId) return null;
    if (this.isEInkMode()) {
      this.ensureSasayakiCueGeometry(cue);
      var geometryTarget = (this.cueGeometryRanges.get(cueId) || [])[0];
      return this.sasayakiScrollForTarget(geometryTarget);
    }
    var targets = this.sasayakiInlineTargetsForCue(cueId);
    if (!targets.length && typeof cue !== 'string') {
      this.wrapSasayakiCue(cue);
      targets = this.sasayakiInlineTargetsForCue(cueId);
    }
    if (!targets.length) return null;
    var range = document.createRange();
    var target = targets[0];
    if (target && target.nodeType === Node.ELEMENT_NODE && target.classList.contains('hoshi-sasayaki-cue')) {
      range.selectNodeContents(target);
      var rangeScroll = this.sasayakiScrollForTarget(range);
      if (rangeScroll !== null && rangeScroll !== undefined) return rangeScroll;
      return this.sasayakiScrollForTarget((this.cueGeometryRanges.get(cueId) || [])[0]);
    }
    var targetScroll = this.sasayakiScrollForTarget(target);
    if (targetScroll !== null && targetScroll !== undefined) return targetScroll;
    return this.sasayakiScrollForTarget((this.cueGeometryRanges.get(cueId) || [])[0]);
  },
  sasayakiMediaScrollForElement: function(element) {
    var context = this.getScrollContext();
    var rect = element.getBoundingClientRect();
    if (!rect || rect.width <= 0 || rect.height <= 0) return null;
    var currentScroll = this.getPagePosition(context);
    var anchor = (context.vertical ? (rect.top + rect.bottom) / 2 : (rect.left + rect.right) / 2) + currentScroll;
    return this.alignToPage(context, anchor);
  },
  sasayakiMediaStopsBeforeCue: function(cue) {
    var context = this.getScrollContext();
    var targetScroll = this.sasayakiCueTargetScroll(cue);
    if (targetScroll === null || targetScroll === undefined) return [];
    return this.sasayakiMediaStopsBetween(this.getPagePosition(context), targetScroll, true, false);
  },
  sasayakiMediaStopsToChapterEnd: function() {
    var context = this.getScrollContext();
    return this.sasayakiMediaStopsBetween(this.getPagePosition(context), this.contentLastPageScroll(context), true, true);
  },
  showSasayakiMediaStop: function(stop) {
    window.hoshiHighlights?.clearSearchHighlight?.();
    var scroll = Number(stop && stop.scroll);
    if (!Number.isFinite(scroll)) return null;
    var context = this.getScrollContext();
    this.setPagePosition(context, scroll);
    return this.calculateProgress();
  },
  highlightSasayakiCue: function(cue, reveal) {
    if (reveal) window.hoshiHighlights?.clearSearchHighlight?.();
    this.clearSasayakiCue();
    var cueId = typeof cue === 'string' ? cue : cue.id;
    if (this.isEInkMode()) {
      this.ensureSasayakiCueGeometry(cue);
      var geometryRanges = this.cueGeometryRanges.get(cueId) || [];
      if (!geometryRanges.length) return null;
       this.activeCueId = cueId;
       var geometryTarget = geometryRanges[0];
       var didScroll = reveal && geometryTarget && this.scrollToRange(geometryTarget);
       this.renderSasayakiOverlay();
      var self = this;
      requestAnimationFrame(function() { self.renderSasayakiOverlay(); });
      if (didScroll) return this.calculateProgress();
      return null;
    }
    var targets = this.sasayakiInlineTargetsForCue(cueId);
    if (!targets.length && typeof cue !== 'string') {
      this.wrapSasayakiCue(cue);
      targets = this.sasayakiInlineTargetsForCue(cueId);
    }
    if (!targets.length) return null;
    this.activeCueId = cueId;
    this.applyInlineSasayakiCue(cueId);
    if (reveal) {
      var range = document.createRange();
      var scrollRange = targets[0];
      if (scrollRange && scrollRange.nodeType === Node.ELEMENT_NODE && scrollRange.classList.contains('hoshi-sasayaki-cue')) {
        range.selectNodeContents(scrollRange);
        scrollRange = range;
      }
      if (this.scrollToRange(scrollRange)) {
        return this.calculateProgress();
      }
    }
    return null;
  },
  unwrap: function(wrappers) {
    var self = this;
    var parents = [];
    wrappers.forEach(function(wrapper) {
      var parent = wrapper.parentNode;
      if (!parent) return;
      while (wrapper.firstChild) {
        parent.insertBefore(wrapper.firstChild, wrapper);
      }
      parent.removeChild(wrapper);
      if (parents.indexOf(parent) < 0) parents.push(parent);
    });
    parents.forEach(function(parent) { self.normalizeReaderText(parent); });
  },
  normalizeReaderText: function(parent) {
    this.domText().normalizeReaderText(this, parent);
  },
  normalizeRubyTextNodes: function(root) {
    this.domText().normalizeRubyTextNodes(root);
  },
  isJapaneseBreakCharacter: function(text) {
    return this.domText().isJapaneseBreakCharacter(text);
  },
  stabilizeRubyAdjacentTextNodes: function(root) {
    this.domText().stabilizeRubyAdjacentTextNodes(this, root);
  },
  fitStandaloneImageParagraphs: function() {
    if (window.hoshiParagraph?.enabled || !this.isVertical()) return;
    var illustrations = [];
    for (var image of document.querySelectorAll('p img.block-img')) {
      var paragraph = image.closest('p');
      if (paragraph.textContent.trim()) continue;
      var isStandalone = Array.from(paragraph.querySelectorAll('*')).every(element =>
        element.contains(image) ||
        (element.localName === 'a' && !element.childElementCount && !element.hasAttribute('href'))
      );
      if (isStandalone) illustrations.push({ image: image, paragraph: paragraph });
    }
    if (!illustrations.length) return;

    // Give image-only paragraphs a default without overriding publisher or user margins.
    var defaults = document.createElement('style');
    defaults.textContent = '@layer hoshi-reader-defaults { .hoshi-standalone-image-paragraph { margin-block: 0; } }';
    document.head.prepend(defaults);
    illustrations.forEach(({ paragraph }) => paragraph.classList.add('hoshi-standalone-image-paragraph'));

    var horizontalInsets = function(style) {
      return [style.marginLeft, style.marginRight, style.paddingLeft, style.paddingRight,
        style.borderLeftWidth, style.borderRightWidth].reduce((sum, value) => sum + (parseFloat(value) || 0), 0);
    };
    var pageContentWidth = this.pageWidth - horizontalInsets(window.getComputedStyle(document.body));
    var pageImageLimit = parseFloat(this.readerCssVariable('--hoshi-image-max-width'));
    // Read all paragraph styles before applying widths that can reflow the columns.
    var widths = illustrations.map(({ paragraph }) =>
      Math.max(1, Math.floor(pageContentWidth - horizontalInsets(window.getComputedStyle(paragraph))))
    );
    illustrations.forEach(({ image }, index) => {
      if (widths[index] < pageImageLimit) image.style.setProperty('--hoshi-image-max-width', widths[index] + 'px');
    });
  },
  centerIsolatedIllustrations: function() {
    if (!document.querySelector('img.block-img, body svg')) return;
    const context = this.getScrollContext();
    const scroll = this.getPagePosition(context);
    const pageOf = rect => {
      const midpoint = context.vertical ? (rect.top + rect.bottom) / 2 : (rect.left + rect.right) / 2;
      return this.alignToPage(context, midpoint + scroll);
    };
    // A second image (including a gaiji), or other visible media, rules out a solo page.
    const pages = new Map();
    for (const element of document.body.querySelectorAll('img, svg, video, canvas, .hoshi-gaiji-fallback')) {
      const rect = element.getBoundingClientRect();
      if (!rect.width || !rect.height) continue;
      const page = pageOf(rect);
      pages.set(page, !pages.has(page) && element.matches('img.block-img, svg') ? { element, rect } : null);
    }

    // Check the closest painted text in each direction without measuring the whole chapter.
    const walker = this.createWalker();
    const range = document.createRange();
    const adjacentTextPage = (element, forward) => {
      walker.currentNode = element;
      let node;
      while ((node = forward ? walker.nextNode() : walker.previousNode())) {
        if (!node.textContent.trim()) continue;
        range.selectNodeContents(node);
        const rects = range.getClientRects();
        for (let i = 0; i < rects.length; i++) {
          const rect = rects[forward ? i : rects.length - 1 - i];
          if (rect.width && rect.height) return pageOf(rect);
        }
      }
    };
    const moves = [];
    for (const [page, illustration] of pages) {
      if (!illustration) continue;
      const { element, rect } = illustration;
      if (adjacentTextPage(element, false) === page || adjacentTextPage(element, true) === page) continue;
      const x = (context.vertical ? 0 : page - scroll) + this.pageWidth / 2 - (rect.left + rect.right) / 2;
      const y = (context.vertical ? page - scroll : 0) + this.pageHeight / 2 - (rect.top + rect.bottom) / 2;
      moves.push({ target: element.closest('.blur-wrapper') || element, x, y });
    }
    // Move the hit target and its clipping wrapper together, without reflowing page breaks.
    for (const { target, x, y } of moves) {
      target.style.translate = x + 'px ' + y + 'px';
    }
  },
  getScrollContext: function() {
    var vertical = this.isVertical();
    var scrollEl = document.body;
    var pageSize = Math.max(1, vertical ? (this.pageHeight || window.innerHeight) : (this.pageWidth || window.innerWidth));
    var totalSize = vertical ? scrollEl.scrollHeight : scrollEl.scrollWidth;
    // Share the last whole-page boundary across turns, jumps and measurement.
    var maxScroll = Math.floor(Math.max(0, totalSize - pageSize) / pageSize) * pageSize;
    return { vertical: vertical, scrollEl: scrollEl, pageSize: pageSize, maxScroll: maxScroll };
  },
  getPagePosition: function(context) {
    if (this.nativeSelectionViewportFrozen) return this.nativeSelectionScrollPosition;
    return context.vertical ? context.scrollEl.scrollTop : context.scrollEl.scrollLeft;
  },
  lockRootViewport: function() {
    var root = document.documentElement;
    var didScroll = false;
    if (root.scrollTop !== 0) {
      root.scrollTop = 0;
      didScroll = true;
    }
    if (root.scrollLeft !== 0) {
      root.scrollLeft = 0;
      didScroll = true;
    }
    if (window.scrollX !== 0 || window.scrollY !== 0) {
      window.scrollTo(0, 0);
      didScroll = true;
    }
    return didScroll;
  },
  assignPagePosition: function(context, position) {
    if (context.vertical) {
      context.scrollEl.scrollTop = position;
    } else {
      context.scrollEl.scrollLeft = position;
    }
    this.lockRootViewport();
  },
  setPagePosition: function(context, position) {
    // Explicit jumps (including narration) supersede an uncommitted drag.
    this.turnPreview = null;
    var clamped = Math.min(Math.max(0, position), context.maxScroll);
    window.lastPageScroll = clamped;
    this.assignPagePosition(context, clamped);
    this.refreshSasayakiCuePresentation();
    this.notifyPageChanged();
    return clamped;
  },
  setNativeSelectionActive: function(active) {
    if (active) this.cancelPageTurn();
    var context = this.getScrollContext();
    if (active) {
      if (this.nativeSelectionActive) return;
      this.nativeSelectionScrollPosition = this.getPagePosition(context);
      this.nativeSelectionActive = true;
      window.lastPageScroll = this.nativeSelectionScrollPosition;
      // Prevent Blink's selection autoscroll instead of undoing it after hit testing
      // has already used the shifted page. Keep logical offsets unchanged.
      if (window.CSS && CSS.supports('overflow', 'clip')) {
        var root = document.documentElement;
        root.style.setProperty('--hoshi-selection-page-x', (context.vertical ? 0 : -this.nativeSelectionScrollPosition) + 'px');
        root.style.setProperty('--hoshi-selection-page-y', (context.vertical ? -this.nativeSelectionScrollPosition : 0) + 'px');
        this.nativeSelectionViewportFrozen = true;
        root.classList.add('hoshi-paged-selection');
      }
      return;
    }
    if (this.nativeSelectionViewportFrozen) {
      document.documentElement.classList.remove('hoshi-paged-selection');
      document.documentElement.style.removeProperty('--hoshi-selection-page-x');
      document.documentElement.style.removeProperty('--hoshi-selection-page-y');
      this.nativeSelectionViewportFrozen = false;
      context = this.getScrollContext();
    }
    if (this.nativeSelectionActive && this.nativeSelectionScrollPosition !== null && this.nativeSelectionScrollPosition !== undefined) {
      var lockedScroll = Math.min(Math.max(0, this.nativeSelectionScrollPosition), context.maxScroll);
      this.assignPagePosition(context, lockedScroll);
      window.lastPageScroll = lockedScroll;
    }
    this.nativeSelectionActive = false;
    this.nativeSelectionScrollPosition = null;
  },
  handlePagedBodyScroll: function() {
    this.lockRootViewport();
    var context = this.getScrollContext();
    if (context.pageSize <= 0) return;
    var currentScroll = this.getPagePosition(context);
    if (this.turnPreview) {
      if (Math.abs(currentScroll - this.turnPreview.target) > 1) {
        this.assignPagePosition(context, this.turnPreview.target);
      }
      return;
    }
    if (this.nativeSelectionActive) {
      var lockedScroll = this.nativeSelectionScrollPosition;
      if (lockedScroll === null || lockedScroll === undefined) {
        lockedScroll = window.lastPageScroll || 0;
      }
      lockedScroll = Math.min(Math.max(0, lockedScroll), context.maxScroll);
      if (Math.abs(currentScroll - lockedScroll) > 0.5) {
        this.assignPagePosition(context, lockedScroll);
      }
      window.lastPageScroll = lockedScroll;
      return;
    }
    var snappedScroll = Math.round(currentScroll / context.pageSize) * context.pageSize;
    snappedScroll = Math.min(Math.max(0, snappedScroll), context.maxScroll);
    if (Math.abs(currentScroll - snappedScroll) > 1) {
      this.assignPagePosition(context, window.lastPageScroll || 0);
    } else {
      window.lastPageScroll = snappedScroll;
    }
  },
  registerSnapScroll: function(initialScroll) {
    if (window.snapScrollRegistered) return;
    window.snapScrollRegistered = true;
    window.lastPageScroll = initialScroll;
    this.lockRootViewport();
    window.addEventListener('scroll', () => {
      if (this.lockRootViewport()) {
        requestAnimationFrame(() => this.lockRootViewport());
      }
    }, { passive: true });
    document.body.addEventListener('scroll', () => {
      this.handlePagedBodyScroll();
    }, { passive: true });
  },
  alignToPage: function(context, offset) {
    return Math.floor(Math.max(0, offset) / context.pageSize) * context.pageSize;
  },
  alignContentStartToPage: function(context, offset) {
    var safeOffset = Math.max(0, offset);
    var nearestPage = Math.round(safeOffset / context.pageSize) * context.pageSize;
    if (Math.abs(safeOffset - nearestPage) < 1) {
      return nearestPage;
    }
    return this.alignToPage(context, safeOffset);
  },
  scrollToRange: function(range) {
    var context = this.getScrollContext();
    if (context.pageSize <= 0) return false;
    var rect = this.getRect(range);
    var currentScroll = this.getPagePosition(context);
    var anchor = (context.vertical ? (rect.top + rect.bottom) / 2 : (rect.left + rect.right) / 2) + currentScroll;
    var targetScroll = Math.min(this.alignToPage(context, anchor), context.maxScroll);
    // WebView can round the assigned CSS offset to a fractional device-pixel position.
    if (Math.abs(targetScroll - currentScroll) < 1) return false;
    this.setPagePosition(context, targetScroll);
    var self = this;
    requestAnimationFrame(function() {
      self.setPagePosition(context, targetScroll);
    });
    return true;
  },
  contentLastPageScroll: function(context) {
    var metrics = this.paginationMetrics || this.buildPaginationMetrics();
    return metrics.maxScroll;
  },
  contentFirstPageScroll: function(context) {
    var metrics = this.paginationMetrics || this.buildPaginationMetrics();
    return metrics.minScroll;
  },
  warmPaginationMetrics: function() {
    if (this.paginationMetrics) return;
    var run = () => {
      if (this.paginationMetrics) return;
      this.buildPaginationMetrics();
    };
    if (window.requestIdleCallback) {
      window.requestIdleCallback(run, { timeout: 1000 });
    } else {
      setTimeout(run, 200);
    }
  },
  // The visible Reader drains these steps synchronously. The hidden renderer yields
  // between bounded batches and checks the native foreground gate before each batch.
  measurementYield: function() {
    return new Promise(resolve => {
      var attempt = () => {
        if (window.HoshiReaderPages?.canMeasure(__HOSHI_RESTORE_TOKEN_LITERAL__) !== false) resolve();
        else setTimeout(schedule, 50);
      };
      var schedule = () => {
        // Repeated idle periods can spend seconds waiting between a few ms of
        // work, especially in a transparent WebView. Queue a low-priority task;
        // the native activity gate and bounded batches still protect reading.
        if (window.scheduler?.postTask) {
          window.scheduler.postTask(attempt, { priority: 'background' });
        } else if (window.MessageChannel) {
          var channel = new window.MessageChannel();
          channel.port1.onmessage = () => {
            channel.port1.close();
            channel.port2.close();
            attempt();
          };
          channel.port2.postMessage(null);
        } else {
          setTimeout(attempt, 0);
        }
      };
      schedule();
    });
  },
  drainMeasurementSteps: async function(steps) {
    while (true) {
      await this.measurementYield();
      // Amortize cheap batches without occupying the renderer for a whole chapter.
      var deadline = window.performance.now() + 4;
      do {
        var step = steps.next();
        if (step.done) return step.value;
      } while (window.performance.now() < deadline);
    }
  },
  buildPaginationMetrics: function() {
    var steps = this.paginationMetricSteps();
    var step;
    do { step = steps.next(); } while (!step.done);
    return step.value;
  },
  adjacentCharacterRects: function(index, range, context, scroll) {
    var nodes = [];
    for (var i = index; i < this.indexedTextNodes.length && nodes.length < 32; i++) {
      var entry = this.indexedTextNodes[i];
      if (nodes.length && nodes[nodes.length - 1].nextSibling !== entry.node) break;
      var text = entry.text;
      // Ruby stabilization produces adjacent one-character text nodes. Keep the
      // DOM intact, but cross the DOM geometry boundary once for the whole run.
      if (text.length !== 1 || !this.textSemantics().isJapaneseBreakCharacter(text) || /\p{Mark}/u.test(text)) break;
      nodes.push(entry.node);
    }
    if (nodes.length < 2) return null;
    range.setStart(nodes[0], 0);
    range.setEnd(nodes[nodes.length - 1], 1);
    var rects = range.getClientRects();
    // CSSOM returns text boxes in content order. Only use an unambiguous one
    // box per node result; collapsed/fragmented boxes retain individual reads.
    var page = null;
    var usable = rects.length === nodes.length;
    for (var rect of rects) {
      var start = (context.vertical ? rect.top : rect.left) + scroll;
      var end = (context.vertical ? rect.bottom : rect.right) + scroll;
      var first = Math.floor((start + 0.5) / context.pageSize);
      var last = Math.floor((end - 0.5) / context.pageSize);
      if (rect.width <= 0 || rect.height <= 0 || first !== last || (page !== null && page !== first)) usable = false;
      page = first;
    }
    // Remember failed runs too, so a crossing group is probed only once.
    return { nodes: nodes, rects: usable ? rects : null, index: 0 };
  },
  paginationMetricSteps: function*() {
    var context = this.getScrollContext();
    var currentScroll = this.getPagePosition(context);
    if (context.pageSize <= 0) {
      var emptyMetrics = { minScroll: 0, maxScroll: 0, totalChars: 0, textRanges: [] };
      this.paginationMetrics = emptyMetrics;
      return emptyMetrics;
    }
    var lastContentEdge = 0;
    var firstContentEdge = null;
    var textRanges = [];
    var totalChars = 0;
    if (!this.indexedTextNodes) this.buildNodeOffsets();
    var entries = this.indexedTextNodes;
    var range = document.createRange();
    var batch = null;
    for (var index = 0; index < entries.length; index++) {
      if (index % 32 === 31) yield;
      var entry = entries[index];
      var node = entry.node;
      var nodeLen = entry.count;
      totalChars += nodeLen;
      // Reveal includes punctuation-only nodes even though progress does not.
      if (!entry.text.trim()) continue;
      if (batch?.nodes[batch.index] !== node) batch = this.adjacentCharacterRects(index, range, context, currentScroll);
      var rects;
      if (batch?.rects) rects = [batch.rects[batch.index]];
      else {
        range.selectNodeContents(node);
        rects = range.getClientRects();
      }
      if (batch) batch.index++;
      var firstRect = rects[0] || range.getBoundingClientRect();
      var first = (context.vertical ? firstRect.top : firstRect.left) + currentScroll;
      var minStart = Infinity;
      var maxEnd = rects.length ? -Infinity : Infinity;
      for (var i = 0; i < rects.length; i++) {
        var rect = rects[i];
        if (rect.width <= 0 || rect.height <= 0) continue;
        var startEdge = (context.vertical ? rect.top : rect.left) + currentScroll;
        var endEdge = (context.vertical ? rect.bottom : rect.right) + currentScroll;
        minStart = Math.min(minStart, startEdge);
        maxEnd = Math.max(maxEnd, endEdge);
        if (nodeLen > 0) {
          firstContentEdge = firstContentEdge === null ? startEdge : Math.min(firstContentEdge, startEdge);
          lastContentEdge = Math.max(lastContentEdge, endEdge);
        }
      }
      // Keep document order and content coordinates for reveal/progress reuse.
      // buildNodeOffsets invalidates these measurements whenever text is wrapped.
      textRanges.push({ node: node, first: first, start: minStart, end: maxEnd, count: nodeLen });
    }

    // Paragraph layout can leave a final publisher ornament after the last text.
    var media = document.querySelectorAll('img, svg, image, video, canvas' + (window.hoshiParagraph?.enabled ? ', p' : ''));
    for (var j = 0; j < media.length; j++) {
      if (j % 32 === 31) yield;
      var mediaRect = media[j].getBoundingClientRect();
      if (mediaRect.width <= 0 || mediaRect.height <= 0) continue;
      var mediaStart = (context.vertical ? mediaRect.top : mediaRect.left) + currentScroll;
      var mediaEnd = (context.vertical ? mediaRect.bottom : mediaRect.right) + currentScroll;
      firstContentEdge = firstContentEdge === null ? mediaStart : Math.min(firstContentEdge, mediaStart);
      lastContentEdge = Math.max(lastContentEdge, mediaEnd);
    }

    var minScroll = firstContentEdge === null ? 0 : Math.min(context.maxScroll, this.alignContentStartToPage(context, firstContentEdge));
    var lastContentScroll = lastContentEdge <= 0 ? 0 : this.alignToPage(context, lastContentEdge - 1);
    var maxScroll = Math.min(context.maxScroll, lastContentScroll);
    var metrics = {
      minScroll: minScroll,
      maxScroll: maxScroll,
      totalChars: totalChars,
      textRanges: textRanges
    };
    this.paginationMetrics = metrics;
    return metrics;
  },
  pageStops: function() {
    var context = this.getScrollContext();
    var last = this.contentLastPageScroll(context);
    return Array.from({ length: Math.floor(last / context.pageSize) + 1 }, (_, i) => i * context.pageSize);
  },
  currentPage: function() {
    var context = this.getScrollContext();
    var scroll = this.turnPreview?.origin ?? this.getPagePosition(context);
    // Use the actual position and absorb device-pixel rounding without scanning text.
    return context.pageSize > 0 ? Math.max(0, Math.round(scroll / context.pageSize)) : 0;
  },
  notifyPageChanged: function() {
    if (window.hoshiReaderPageReporting && window.HoshiReaderPage?.postMessage) {
      window.HoshiReaderPage.postMessage(__HOSHI_RESTORE_TOKEN_LITERAL__, this.currentPage());
    }
  },
  calculatePageStartsForMeasurement: async function() {
    if (!this.paginationMetrics) await this.drainMeasurementSteps(this.paginationMetricSteps());
    return this.drainMeasurementSteps(this.pageStartSteps());
  },
  calculatePageStarts: function() {
    var steps = this.pageStartSteps();
    var step;
    do { step = steps.next(); } while (!step.done);
    return step.value;
  },
  pageStartSteps: function*() {
    var context = this.getScrollContext();
    var scroll = this.getPagePosition(context);
    var metrics = this.paginationMetrics || this.buildPaginationMetrics();
    var stops = this.pageStops();
    var starts = new Array(stops.length).fill(null);
    var work = 0;
    var range = document.createRange();
    for (var entry of metrics.textRanges) {
      if (++work % 32 === 0) yield;
      if (!entry.count || !Number.isFinite(entry.start) || !Number.isFinite(entry.end)) continue;
      var firstPage = Math.max(0, Math.min(stops.length - 1, Math.floor(entry.start / context.pageSize)));
      var lastPage = Math.min(stops.length - 1, Math.floor((entry.end - 0.5) / context.pageSize));
      var text = entry.node.textContent;
      var countedOffset = 0;
      var countedCharacters = 0;
      for (var page = firstPage; page <= lastPage; page++) {
        if (++work % 32 === 0) yield;
        if (starts[page] !== null) continue;
        var count = 0;
        if (entry.start < stops[page] - 0.5) {
          // Search UTF-16 directly, keeping both ends on code-point boundaries.
          // Page stops are ordered, so count each intervening prefix only once.
          var low = countedOffset, high = text.length;
          while (low < high) {
            var mid = Math.floor((low + high) / 2);
            var code = text.charCodeAt(mid);
            if (mid > low && code >= 0xDC00 && code <= 0xDFFF &&
                text.charCodeAt(mid - 1) >= 0xD800 && text.charCodeAt(mid - 1) <= 0xDBFF) mid--;
            var next = mid + (text.codePointAt(mid) > 0xFFFF ? 2 : 1);
            range.setStart(entry.node, mid);
            range.setEnd(entry.node, next);
            var rect = this.getRect(range);
            var edge = (context.vertical ? rect.top : rect.left) + scroll;
            if (edge < stops[page] - 0.5) low = next;
            else high = mid;
          }
          while (countedOffset < low) {
            var end = Math.min(low, countedOffset + 4096);
            if (end < low && text.charCodeAt(end) >= 0xDC00 && text.charCodeAt(end) <= 0xDFFF &&
                text.charCodeAt(end - 1) >= 0xD800 && text.charCodeAt(end - 1) <= 0xDBFF) end--;
            countedCharacters += this.countChars(text.slice(countedOffset, end));
            countedOffset = end;
            if (countedOffset < low) yield;
          }
          count = countedCharacters;
        }
        // A hanging punctuation/whitespace suffix can extend into this page
        // after all counted characters have ended. A later node can still be
        // in the previous column; let the next actual text on this page win.
        if (count >= entry.count) continue;
        starts[page] = this.nodeStartOffsets.get(entry.node) + count;
      }
    }
    // Images and blank pages share the next text position, but retain their page.
    for (var page = starts.length - 1; page >= 0; page--) {
      starts[page] ??= starts[page + 1] ?? metrics.totalChars;
    }
    return starts;
  },
  calculateProgress: function() {
    var context = this.getScrollContext();
    var painted = this.getPagePosition(context);
    return this.progressAtScroll(context, painted, this.turnPreview?.origin ?? painted);
  },
  progressAtScroll: function(context, painted, scroll) {
    var metrics = this.paginationMetrics || this.buildPaginationMetrics();
    // Match pageStartSteps: device-pixel rounding can put a page's first glyph
    // just before the painted edge even though it starts on this page.
    var startThreshold = scroll - 0.5;
    var exploredChars = 0;
    for (var entry of metrics.textRanges) {
      if (entry.count <= 0) continue;
      if (entry.end <= scroll) exploredChars += entry.count;
      else if (entry.start < startThreshold) exploredChars += this.countCharsBeforeViewport(entry.node, context, scroll - painted);
    }
    return metrics.totalChars > 0 ? exploredChars / metrics.totalChars : 0;
  },
  restoreProgress: async function(progress) {
    await document.fonts.ready;
    var context = this.getScrollContext();
    if (context.pageSize <= 0) {
      this.registerSnapScroll(0);
      this.notifyRestoreComplete();
      return;
    }
    if (progress <= 0) {
      this.setPagePosition(context, 0);
      this.registerSnapScroll(0);
      this.notifyRestoreComplete();
      return;
    }
    if (progress >= 0.99) {
      var lastPage = this.contentLastPageScroll(context);
      lastPage = Math.max(0, lastPage);
      this.setPagePosition(context, lastPage);
      requestAnimationFrame(() => {
        this.setPagePosition(context, lastPage);
        this.registerSnapScroll(lastPage);
        requestAnimationFrame(() => this.notifyRestoreComplete());
      });
      return;
    }
    if (!this.indexedTextNodes) this.buildNodeOffsets();
    var targetCharCount = Math.ceil(this.indexedCharCount * progress);
    var low = 0, high = this.indexedTextNodes.length;
    // Node end offsets are monotonic even with punctuation-only nodes.
    while (low < high) {
      var mid = Math.floor((low + high) / 2);
      var entry = this.indexedTextNodes[mid];
      if (this.nodeStartOffsets.get(entry.node) + entry.count <= targetCharCount) low = mid + 1;
      else high = mid;
    }
    var targetNode = this.indexedTextNodes[low]?.node;
    if (targetNode) {
      var targetOffset = this.textOffsetForCharCount(targetNode, targetCharCount - this.nodeStartOffsets.get(targetNode));
      var range = document.createRange();
      var targetText = targetNode.textContent || '';
      var targetChar = String.fromCodePoint(targetText.codePointAt(targetOffset));
      range.setStart(targetNode, targetOffset);
      range.setEnd(targetNode, Math.min(targetText.length, targetOffset + Math.max(1, targetChar.length)));
      var rect = this.getRect(range);
      var currentScroll = this.getPagePosition(context);
      var anchor = (context.vertical ? rect.top : rect.left) + currentScroll;
      var targetScroll = this.alignToPage(context, anchor);
      this.setPagePosition(context, targetScroll);
      requestAnimationFrame(() => {
        this.setPagePosition(context, targetScroll);
        this.registerSnapScroll(targetScroll);
      });
    } else {
      var firstPage = this.contentFirstPageScroll(context);
      this.setPagePosition(context, firstPage);
      this.registerSnapScroll(firstPage);
    }
    requestAnimationFrame(() => {
      requestAnimationFrame(() => this.notifyRestoreComplete());
    });
  },
  jumpToFragment: async function(fragment) {
    await document.fonts.ready;
    var context = this.getScrollContext();
    var rawFragment = (fragment || '').trim();
    var target = rawFragment && (document.getElementById(rawFragment) || document.getElementsByName(rawFragment)[0]);
    if (context.pageSize <= 0 || !target) {
      this.registerSnapScroll(this.getPagePosition(context));
      this.notifyRestoreComplete();
      return false;
    }
    var rect = this.getRect(target);
    var currentScroll = this.getPagePosition(context);
    var anchor = (context.vertical ? rect.top : rect.left) + currentScroll;
    var targetScroll = this.alignToPage(context, anchor);
    this.setPagePosition(context, targetScroll);
    requestAnimationFrame(() => {
      this.setPagePosition(context, targetScroll);
      this.registerSnapScroll(targetScroll);
      requestAnimationFrame(() => this.notifyRestoreComplete());
    });
    return true;
  },
  paginateWithProgress: function(direction) {
    // Return the accepted page and its progress together, before reveal frames paint.
    var result = this.paginate(direction);
    return result === 'scrolled' ? this.calculateProgress() : result;
  },
  paginate: function(direction) {
    window.hoshiHighlights?.clearSearchHighlight?.();
    if (this.nativeSelectionActive || this.turnPreview) return "blocked";
    window.hoshiParagraph?.finishTextAnimation();
    var context = this.getScrollContext();
    var target = this.adjacentPage(context, direction);
    if (target === null) return "limit";
    this.setPagePosition(context, target);
    if (direction === "forward") window.hoshiParagraph?.animatePage();
    return "scrolled";
  },
  adjacentPage: function(context, direction) {
    if (context.pageSize <= 0) return null;
    var currentScroll = this.getPagePosition(context);
    var metrics = this.paginationMetrics || this.buildPaginationMetrics();
    if (direction === "forward") {
      var next = Math.round((currentScroll + context.pageSize) / context.pageSize) * context.pageSize;
      next = Math.min(next, metrics.maxScroll);
      return next > currentScroll + 1 ? next : null;
    }
    if (currentScroll <= metrics.minScroll + 1) return null;
    var previous = Math.floor((currentScroll - 1) / context.pageSize) * context.pageSize;
    return Math.max(metrics.minScroll, previous);
  },
  // Only the physical viewport moves under the native sheet. Page reporting,
  // progress and the snap anchor continue to refer to the committed page.
  previewPageTurn: function(direction) {
    if (this.nativeSelectionActive || this.turnPreview || window.hoshiParagraph?.enabled) return "blocked";
    var context = this.getScrollContext();
    var target = this.adjacentPage(context, direction);
    if (target === null) return "limit";
    this.turnPreview = { origin: this.getPagePosition(context), target: target, direction: direction };
    this.assignPagePosition(context, target);
    return "preview";
  },
  // Read the preview label without notifying the page or bookmark bridges.
  previewPageWithPosition: function(direction) {
    var result = this.previewPageTurn(direction);
    if (result !== "preview") return result;
    var context = this.getScrollContext();
    var painted = this.getPagePosition(context);
    var progress = this.progressAtScroll(context, painted, painted);
    this.turnPreview.label = { scroll: painted, progress: progress, metrics: this.paginationMetrics };
    return [Math.round(painted / context.pageSize), progress];
  },
  cancelPageTurn: function() {
    var preview = this.turnPreview;
    if (!preview) return;
    this.turnPreview = null;
    this.assignPagePosition(this.getScrollContext(), preview.origin);
  },
  commitPageTurn: function(direction) {
    var preview = this.turnPreview;
    if (!preview || preview.direction !== direction || this.nativeSelectionActive) return "blocked";
    window.hoshiHighlights?.clearSearchHighlight?.();
    var context = this.getScrollContext();
    this.setPagePosition(context, preview.target);
    // A highlight or layout rebuild invalidates the measurements, even when
    // the physical page has stayed the same.
    var label = preview.label;
    if (label && label.metrics === this.paginationMetrics && label.scroll === this.getPagePosition(context)) {
      return label.progress;
    }
    return this.calculateProgress();
  }
};
__HOSHI_READER_PARAGRAPH_SCRIPT__
window.hoshiParagraph.enabled = __HOSHI_PARAGRAPH_ENABLED__;
if (window.hoshiParagraph.enabled) window.hoshiParagraph.installTapHandler();
window.hoshiParagraph.configureAnimation(__HOSHI_PARAGRAPH_TEXT_ANIMATION__, __HOSHI_PARAGRAPH_TEXT_SPEED__);
window.addEventListener('pagehide', () => window.hoshiParagraph.finishTextAnimation());
__HOSHI_HIGHLIGHTS_SCRIPT__
window.hoshiReader.initialize = function() {
  if (window.hoshiReader.didInitialize) return;
  window.hoshiReader.didInitialize = true;
  window.hoshiReaderViewport.ensureDeviceViewport();
  var pageHeight = window.innerHeight;
  var pageWidth = window.innerWidth;
  document.documentElement.style.setProperty('--hoshi-vertical-padding-block', (window.innerHeight * __HOSHI_VERTICAL_PADDING_BLOCK_RATIO__) + 'px');
  document.documentElement.style.setProperty('--hoshi-vertical-padding-gap', (window.innerHeight * __HOSHI_VERTICAL_PADDING_GAP_RATIO__) + 'px');
  document.documentElement.style.setProperty('--page-height', pageHeight + 'px');
  document.documentElement.style.setProperty('--hoshi-reader-visible-height', window.innerHeight + 'px');
  document.documentElement.style.setProperty('--page-width', pageWidth + 'px');
  document.documentElement.style.setProperty('--hoshi-image-max-width', Math.max(1, Math.floor(pageWidth * __HOSHI_IMAGE_WIDTH_VIEWPORT_RATIO__) - __HOSHI_IMAGE_WIDTH_REDUCTION_PX__) + 'px');
  document.documentElement.style.setProperty('--hoshi-image-max-height', Math.max(1, Math.floor(window.innerHeight * __HOSHI_IMAGE_HEIGHT_VIEWPORT_RATIO__)) + 'px');
  window.hoshiReader.pageHeight = pageHeight;
  window.hoshiReader.pageWidth = pageWidth;
  var imageReferencesReady = window.hoshiReaderMeasurement ? Promise.resolve()
    : window.hoshiReaderMediaSemantics.loadImageReferenceCounts();
  var hasImages = !!document.querySelector('img');
  var imageSetupPromise = window.hoshiReaderMediaSemantics.setupReaderImages(document, {
    blurImages: __HOSHI_BLUR_IMAGES__,
    imageBridge: window.HoshiReaderImage,
    waitForImages: true
  });
  var selectedFontReady = window.hoshiReaderViewport.preloadBodyFont();
  var spacer = document.createElement('div');
  spacer.style.height = __HOSHI_TRAILING_SPACER_HEIGHT_LITERAL__;
  spacer.style.width = __HOSHI_TRAILING_SPACER_WIDTH_LITERAL__;
  spacer.style.display = 'block';
  spacer.style.breakInside = 'avoid';
  document.body.appendChild(spacer);
  var prepare = async () => {
    if (window.hoshiReaderMeasurement) await this.measurementYield();
    // Prepare the final DOM while document-start preparation still suppresses
    // publisher layout. Only cross-page fragment detection needs visible geometry.
    window.hoshiReader.normalizeRubyTextNodes();
    window.hoshiReader.stabilizeRubyAdjacentTextNodes();
    if (window.hoshiParagraph.enabled) {
      window.hoshiParagraph.layoutParagraphs(__HOSHI_PARAGRAPH_MAX_SENTENCES__, __HOSHI_PARAGRAPH_SPLIT_DIALOGUE__);
    }
    if (selectedFontReady) await selectedFontReady;
    if (window.hoshiReaderMeasurement) await this.measurementYield();
    window.hoshiReaderDocumentPreparation?.resume();
    await Promise.all([document.fonts && document.fonts.ready, imageSetupPromise]);
    if (hasImages) window.hoshiReader.fitStandaloneImageParagraphs();
    // Image load/error handlers and fonts have settled. The first geometry
    // read below flushes any changes to the illustration widths.
    if (window.hoshiReaderMeasurement) await window.hoshiReader.measurementYield();
    if (window.hoshiParagraph.enabled) {
      window.hoshiParagraph.fragmentBlocks();
    }
    window.hoshiReader.centerIsolatedIllustrations();
    var installHighlights = __HOSHI_INITIAL_HIGHLIGHTS__;
    if (installHighlights) {
      await imageReferencesReady;
      installHighlights();
    }
    window.hoshiReader.buildNodeOffsets();
    await imageReferencesReady;
    __HOSHI_RESTORE_SCRIPTS__
  };
  prepare();
};
window.addEventListener('load', function() {
  window.hoshiReader.initialize();
});
if (document.readyState === 'complete') {
  window.hoshiReader.initialize();
}
