(function () {
    function label(button) { return button.innerText.replace(/\s+/g, ' ').trim(); }
    var cards = Array.from(document.querySelectorAll('button')).filter(function (button) {
        return label(button).indexOf('Покупка в Пятёрочке') === 0;
    });
    var index = __INDEX__, card = cards[index];
    window.__cashbackX5Receipt = null;
    if (!card) return;
    var text = label(card);
    var occurrence = cards.slice(0, index).filter(function (other) { return label(other) === text; }).length;
    window.__cashbackX5Receipt = { text: text, occurrence: occurrence };
    card.click();
})()
