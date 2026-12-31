// The presentation's page: one slide at a time, and in a slide one picture at a time. Its address says which: #12, #12.2
(() => {
  const $ = (css, from = document) => from.querySelector(css);
  const slides = [...document.querySelectorAll('.slide')];
  const all = $('dialog.all'), larger = $('dialog.larger');
  const moments = (slide) => [...slide.querySelectorAll('figure')];
  let at = 0, moment = 0;

  function show(slide, which = 0) {
    at = Math.max(0, Math.min(slides.length - 1, slide));
    const pictures = moments(slides[at]);
    moment = Math.max(0, Math.min(pictures.length - 1, which));
    slides.forEach((s, i) => s.classList.toggle('is-shown', i === at));
    pictures.forEach((p, i) => p.classList.toggle('is-shown', i === moment));
    slides[at].querySelectorAll('.moments li').forEach((dot, i) => dot.classList.toggle('is-seen', i <= moment));
    // the next picture is there when it is wanted; those of a site are fetched no sooner
    const near = [...pictures.slice(moment), ...(slides[at + 1] ? moments(slides[at + 1]) : [])];
    near.slice(0, 2).forEach((p) => { $('img', p).loading = 'eager'; });
    const address = `#${at + 1}${moment ? `.${moment + 1}` : ''}`;
    if (location.hash !== address) history.replaceState(null, '', address);
    $('.progress i').style.width = `${(100 * at) / (slides.length - 1)}%`;
    $('.bar output').textContent = `${at + 1} / ${slides.length}`;
    $('[data-go=back]').disabled = at === 0 && moment === 0;
    $('[data-go=on]').disabled = at === slides.length - 1;
  }
  const go = {
    on: () => (moment < moments(slides[at]).length - 1 ? show(at, moment + 1) : show(at + 1)),
    back: () => (moment ? show(at, moment - 1) : at && show(at - 1, Infinity)),
    all: () => {
      $('ol', all).replaceChildren(...slides.map((slide, i) => {
        const item = document.createElement('li'), link = document.createElement('a');
        const picture = moments(slide).at(-1);
        link.href = `#${i + 1}`;
        if (i === at) link.setAttribute('aria-current', 'true');
        const look = document.createElement(picture ? 'img' : 'b');
        if (picture) { look.loading = 'lazy'; look.src = $('img', picture).src; look.alt = ''; } else look.textContent = slide.getAttribute('aria-label');
        link.append(look);
        if (picture) { const said = document.createElement('span'); said.textContent = slide.getAttribute('aria-label'); link.append(said); }
        // also when it is the slide already shown
        link.addEventListener('click', () => all.close());
        item.append(link);
        return item;
      }));
      all.showModal();
      $('[aria-current]', all).scrollIntoView({ block: 'center' });
    },
  };

  const fromTheAddress = () => {
    const [, slide, which] = /^#(\d+)(?:\.(\d+))?$/.exec(location.hash) ?? [];
    show(slide ? slide - 1 : 0, which ? which - 1 : 0);
  };
  addEventListener('hashchange', fromTheAddress);
  document.querySelectorAll('[data-go]').forEach((button) => button.addEventListener('click', () => go[button.dataset.go]()));
  document.querySelectorAll('figure button').forEach((button) => button.addEventListener('click', () => {
    const image = $('img', button).cloneNode();
    image.addEventListener('click', () => larger.close());
    larger.append(image);
    larger.showModal();
  }));
  larger.addEventListener('close', () => $('img', larger).remove());

  addEventListener('keydown', (e) => {
    if ($('dialog[open]') || e.ctrlKey || e.metaKey || e.altKey) return;
    // Space presses the button or follows the link that has the focus
    const pressed = e.key === ' ' && e.target.closest('button, a') ? '' : e.key;
    const does = { ArrowRight: go.on, PageDown: go.on, ' ': go.on, ArrowLeft: go.back, PageUp: go.back, Home: () => show(0), End: () => show(slides.length - 1), o: go.all }[pressed];
    if (does) { e.preventDefault(); does(); }
  });
  let from;
  addEventListener('touchstart', (e) => { from = e.touches.length === 1 && !$('dialog[open]') ? e.touches[0] : undefined; }, { passive: true });
  addEventListener('touchmove', (e) => {
    if (!from || e.touches.length > 1) { from = undefined; return; }
    const x = e.touches[0].clientX - from.clientX, y = e.touches[0].clientY - from.clientY;
    if (Math.abs(x) < 50 || Math.abs(x) < 2 * Math.abs(y)) return;
    from = undefined;
    go[x < 0 ? 'on' : 'back']();
  }, { passive: true });

  // on paper, all of them
  addEventListener('beforeprint', () => [...document.images].forEach((img) => { img.loading = 'eager'; }));

  fromTheAddress();
})();
