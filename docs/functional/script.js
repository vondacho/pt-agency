// The list of all the scenarios: those that say what is looked for. The tree: all open, or all closed.
(() => {
  const wanted = document.querySelector('#wanted');
  if (wanted) {
    const rows = [...document.querySelectorAll('#scenarios tbody tr')];
    const simple = (text) => text.normalize('NFD').replace(/\p{M}/gu, '').replaceAll('’', "'").toLowerCase();
    const said = rows.map((row) => simple(`${row.textContent} ${row.dataset.said}`));
    const find = () => {
      const words = simple(wanted.value).trim().replace(/\s+/g, ' ');
      let left = 0;
      rows.forEach((row, i) => { row.hidden = !said[i].includes(words); left += row.hidden ? 0 : 1; });
      document.querySelector('output').textContent = left === 1 ? '1 scenario' : `${left} scenarios`;
      history.replaceState(null, '', words ? `#${encodeURIComponent(wanted.value.trim())}` : location.pathname);
    };
    try { wanted.value = decodeURIComponent(location.hash.slice(1)); } catch { /* not ours */ }
    if (wanted.value) find();
    wanted.addEventListener('input', find);
  }
  const all = (open) => document.querySelectorAll('.tree details').forEach((d) => { d.open = open; });
  document.querySelector('[data-open]')?.addEventListener('click', () => all(true));
  document.querySelector('[data-close]')?.addEventListener('click', () => all(false));
})();
