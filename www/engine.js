window.PR_REMOTE_ENGINE = {
  realClick: function (el) {
    if (!el) return;
    try {
      el.scrollIntoView({ block: 'center', behavior: 'instant' });
    } catch (e) {}

    var rect = el.getBoundingClientRect();
    var cx = rect.left + rect.width / 2;
    var cy = rect.top + rect.height / 2;
    var target = document.elementFromPoint(cx, cy) || el;

    var events = ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'];
    for (var i = 0; i < events.length; i++) {
      try {
        target.dispatchEvent(new MouseEvent(events[i], {
          bubbles: true,
          cancelable: true,
          view: window,
          clientX: cx,
          clientY: cy
        }));
      } catch (err) {}
    }
    try { el.click(); } catch (err) {}
  },

  runPrStep: function () {
    var url = window.location.href;
    if (url.indexOf('/login') !== -1 || document.querySelector('input[type="password"]')) {
      return 'LOGIN_REQUIRED';
    }

    if (url.indexOf('/my-tasks') !== -1 && url.indexOf('open=') === -1) {
      window.location.href = 'https://pr.social/tasks';
      return 'REDIRECT_TASKS';
    }

    var bodyText = document.body ? document.body.innerText : '';
    if (bodyText.indexOf('No tasks on Instagram right now') !== -1) {
      return 'NO_TASKS';
    }

    var allClickables = Array.prototype.slice.call(
      document.querySelectorAll('button, a, div[role="button"], span[role="button"]')
    );

    // 1. Retry or skip full task
    for (var i = 0; i < allClickables.length; i++) {
      var t = (allClickables[i].innerText || '').trim();
      if (t.indexOf('Try again') !== -1) {
        this.realClick(allClickables[i]);
        return 'RETRY';
      }
      if (bodyText.indexOf('All places are taken') !== -1 && t.indexOf('Next task') !== -1) {
        this.realClick(allClickables[i]);
        return 'SKIPPED_FULL';
      }
    }

    // 2. Resume task in progress
    if (bodyText.indexOf('Task in progress') !== -1 &&
        bodyText.indexOf('Open the profile') === -1 &&
        bodyText.indexOf('Open the post') === -1) {
      for (var j = 0; j < allClickables.length; j++) {
        if ((allClickables[j].innerText || '').trim() === 'Continue') {
          this.realClick(allClickables[j]);
          return 'CONTINUED_TASK';
        }
      }
    }

    // 3. Extract Instagram target URL if visible
    var anchors = document.querySelectorAll('a');
    for (var a = 0; a < anchors.length; a++) {
      if (anchors[a].href && anchors[a].href.indexOf('instagram.com/') !== -1) {
        return 'OPEN_IG|' + anchors[a].href;
      }
    }

    var textEls = document.querySelectorAll('span, div, p');
    for (var k = 0; k < textEls.length; k++) {
      var txt = textEls[k].innerText || '';
      if (txt.indexOf('www.instagr') !== -1 || txt.indexOf('instagram.com/') !== -1) {
        var match = txt.match(/https?:\/\/[^\s]+/);
        if (match) return 'OPEN_IG|' + match[0];
      }
    }

    // 4. Wait during countdown
    if (/Start in \d+\s*s/i.test(bodyText)) {
      return 'COUNTDOWN_WAIT';
    }

    // 5. Click orange Start button inside modal (matches "Start", "Start • $0.0021", "Start - $0.002", etc.)
    var buttons = document.querySelectorAll('button');
    for (var b = 0; b < buttons.length; b++) {
      var btn = buttons[b];
      var bText = (btn.innerText || btn.textContent || '').replace(/\s+/g, ' ').trim();
      var rect = btn.getBoundingClientRect();
      if (rect.width > 60 && rect.height > 20 && !btn.disabled) {
        if (bText === 'Start' || (bText.indexOf('Start') === 0 && bText.indexOf('$') !== -1)) {
          this.realClick(btn);
          return 'CLICKED_START';
        }
      }
    }

    // 6. Do not click background cards if modal is already open
    if (url.indexOf('open=') !== -1 ||
        bodyText.indexOf('REWARD') !== -1 ||
        bodyText.indexOf('PLACES LEFT') !== -1 ||
        bodyText.indexOf('Open the profile') !== -1 ||
        bodyText.indexOf('Open the post') !== -1) {
      return 'MODAL_OPEN_WAITING';
    }

    // 7. Click the first task card in the feed
    var allDivs = document.querySelectorAll('div, li, a');
    for (var d = 0; d < allDivs.length; d++) {
      var el = allDivs[d];
      var cardTxt = (el.innerText || '').trim();
      var cRect = el.getBoundingClientRect();
      if ((cardTxt.indexOf('Follow on Instagram') === 0 || cardTxt.indexOf('Like on Instagram') === 0) &&
          cardTxt.indexOf('On review') === -1 &&
          cRect.width > 150 &&
          cRect.height > 40 &&
          cRect.height < 140) {
        this.realClick(el);
        return 'OPENED_MODAL';
      }
    }

    return 'SCANNING';
  },

  runIgStep: function (isPost) {
    if (window.location.href.indexOf('/accounts/login') !== -1) return 'LOGIN_REQUIRED';

    var clickables = Array.prototype.slice.call(
      document.querySelectorAll('button, div[role="button"]')
    );

    for (var i = 0; i < clickables.length; i++) {
      if ((clickables[i].innerText || '').trim() === 'Continue') {
        this.realClick(clickables[i]);
        return 'CONTINUED';
      }
    }

    if (isPost) {
      if (document.querySelector('svg[aria-label="Unlike"]')) return 'ALREADY_LIKED';
      var likeSvg = document.querySelector('svg[aria-label="Like"]');
      if (likeSvg) {
        var btn = likeSvg.closest('[role="button"]') || likeSvg.closest('button') || likeSvg.parentElement;
        if (btn) {
          this.realClick(btn);
          return 'LIKED';
        }
      }
      return 'LIKE_NOT_FOUND';
    } else {
      var btns = Array.prototype.slice.call(
        document.querySelectorAll('header button, main button, div[role="button"]')
      );
      for (var j = 0; j < btns.length; j++) {
        var txt = (btns[j].innerText || '').trim();
        if (txt === 'Follow' || txt === 'Follow Back') {
          this.realClick(btns[j]);
          return 'FOLLOWED';
        }
        if (txt === 'Following' || txt === 'Requested') {
          return 'ALREADY_FOLLOWING';
        }
      }
      return 'FOLLOW_NOT_FOUND';
    }
  },

  runVerifyStep: function () {
    var btns = Array.prototype.slice.call(
      document.querySelectorAll('button, a, div[role="button"]')
    );
    for (var i = 0; i < btns.length; i++) {
      var txt = btns[i].innerText || '';
      if (txt.indexOf('Check my') !== -1 || txt.indexOf('Confirm your') !== -1 || txt.indexOf('Confirm') !== -1) {
        this.realClick(btns[i]);
        return 'CHECKED';
      }
    }
    return 'NO_CHECK';
  },

  runNextStep: function () {
    var btns = Array.prototype.slice.call(document.querySelectorAll('button, a'));
    for (var i = 0; i < btns.length; i++) {
      if ((btns[i].innerText || '').trim().indexOf('Next') === 0) {
        this.realClick(btns[i]);
        break;
      }
    }
  }
};
