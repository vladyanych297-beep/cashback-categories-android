(function () {
    var api = window.__esiAuchan, all = api.history(), range = api.limits();
    var heading = Array.from(document.querySelectorAll('h1')).some(function (n) { return api.text(n) === 'Мои покупки'; });
    if (!heading) return JSON.stringify({ready:false});
    var sorted = all.every(function (r, i) { return i === 0 || all[i - 1].date >= r.date; });
    var reachedStart = sorted && all.some(function (r) { return r.date < range.start; });
    var more = document.querySelector('#showMoreButton');
    var empty = /пока нет покупок|покупок пока нет|нет операций|покупки отсутствуют/i.test(document.body.innerText);
    return JSON.stringify({ready:all.length > 0 || empty, count:api.activeHistory().length, more:!!more && !reachedStart});
})();
