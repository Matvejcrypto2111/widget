package dev.hyperwidgets

class Template(val name: String, val about: String, html: String, script: String = "", config: String = "{}") {
    val files = mapOf(
        "index.html" to html,
        "style.css" to "#root { background: #1E1F24; border-radius: 20px; padding: 12px; height: 100%; }\n" +
            "p { font-size: 14px; }\n.dim { color: #9AA0A6; }",
        "script.js" to script,
        "config.json" to config
    )
}

private fun card(body: String) = "<div id=\"root\">\n$body\n</div>"

val templates = listOf(
    Template("Пустой", "Чистый проект", card("<h2>Мой виджет</h2>")),
    Template("Часы", "Нативные часы с секундами и дата",
        card("<clock></clock>\n<p id=\"date\"></p>"),
        "HyperWidgets.widget.setText('date', HyperWidgets.device.getTime().date);"),
    Template("Календарь", "Сегодняшняя дата", card("<h1 id=\"d\"></h1>"),
        "HyperWidgets.widget.setText('d', HyperWidgets.device.getTime().date);"),
    Template("Погода", "Open-Meteo; координаты задаются в config.json",
        card("<h1 id=\"t\">…</h1>\n<p class=\"dim\" id=\"w\"></p>"),
        """const c = HyperWidgets.config;
const r = HyperWidgets.network.fetch('https://api.open-meteo.com/v1/forecast?latitude=' + c.lat +
  '&longitude=' + c.lon + '&current=temperature_2m,wind_speed_10m', {cache: 900});
if (r.ok) {
  const now = r.json().current;
  HyperWidgets.widget.setText('t', Math.round(now.temperature_2m) + ' °C');
  HyperWidgets.widget.setText('w', c.city + ', ветер ' + now.wind_speed_10m + ' км/ч');
} else HyperWidgets.widget.setText('w', 'Ошибка: ' + (r.error || r.status));""",
        "{\"city\": \"Москва\", \"lat\": 55.75, \"lon\": 37.62}"),
    Template("Батарея", "Заряд и состояние зарядки",
        card("<h1 id=\"l\"></h1>\n<progress id=\"bar\"></progress>\n<p class=\"dim\" id=\"s\"></p>"),
        """const b = HyperWidgets.device.getBattery();
HyperWidgets.widget.setText('l', b.level + '%');
HyperWidgets.widget.setProgress('bar', b.level);
HyperWidgets.widget.setText('s', (b.charging ? 'Заряжается' : 'Не заряжается') + ', ' + b.temperature + ' °C');"""),
    Template("Мониторинг", "Память и хранилище",
        card("<p id=\"r\"></p>\n<progress id=\"rb\"></progress>\n<p id=\"s\"></p>\n<progress id=\"sb\"></progress>"),
        """const gb = v => (v / 1073741824).toFixed(1) + ' ГБ';
for (const [id, name, m] of [['r', 'ОЗУ', HyperWidgets.device.getRam()], ['s', 'Память', HyperWidgets.device.getStorage()]]) {
  HyperWidgets.widget.setText(id, name + ': свободно ' + gb(m.free) + ' из ' + gb(m.total));
  HyperWidgets.widget.setProgress(id + 'b', 100 - 100 * m.free / m.total);
}"""),
    Template("Новости", "Заголовки Hacker News",
        card("<h3>Hacker News</h3>\n<p id=\"n0\">…</p>\n<p id=\"n1\"></p>\n<p id=\"n2\"></p>"),
        """const r = HyperWidgets.network.fetch('https://hn.algolia.com/api/v1/search?tags=front_page', {cache: 900});
if (r.ok) r.json().hits.slice(0, 3).forEach((h, i) => HyperWidgets.widget.setText('n' + i, '• ' + h.title));
else HyperWidgets.widget.setText('n0', 'Ошибка сети');"""),
    Template("Курсы валют", "Курс к рублю, open.er-api.com",
        card("<h3>Курсы, ₽</h3>\n<p id=\"usd\">…</p>\n<p id=\"eur\"></p>"),
        """const r = HyperWidgets.network.fetch('https://open.er-api.com/v6/latest/RUB', {cache: 3600});
if (r.ok) {
  const k = r.json().rates;
  HyperWidgets.widget.setText('usd', 'USD ' + (1 / k.USD).toFixed(2));
  HyperWidgets.widget.setText('eur', 'EUR ' + (1 / k.EUR).toFixed(2));
} else HyperWidgets.widget.setText('usd', 'Ошибка сети');"""),
    Template("Задачи", "Список из config.json, кнопка отмечает выполненное",
        card("<h3>Задачи</h3>\n<p id=\"t\"></p>\n<button data-action=\"done\">Готово</button>\n<button data-action=\"reset\">Сброс</button>"),
        """let n = HyperWidgets.storage.get('done') || 0;
if (HyperWidgets.action === 'done') n++;
if (HyperWidgets.action === 'reset') n = 0;
HyperWidgets.storage.set('done', n);
HyperWidgets.widget.setText('t', HyperWidgets.config.tasks[n] || 'Всё сделано');""",
        "{\"tasks\": [\"Купить хлеб\", \"Позвонить\", \"Прогулка\"]}"),
    Template("Заметки", "Текст из параметра экземпляра", card("<p id=\"n\"></p>"),
        "HyperWidgets.widget.setText('n', HyperWidgets.config.param || 'Задайте параметр при добавлении виджета');"),
    Template("Сеть", "Тип подключения", card("<h2 id=\"n\"></h2>"),
        "HyperWidgets.widget.setText('n', 'Сеть: ' + HyperWidgets.device.getNetwork());"),
    Template("Панель", "Дата, заряд и модель",
        card("<h2 id=\"d\"></h2>\n<p id=\"b\"></p>\n<p class=\"dim\" id=\"m\"></p>\n<button data-action=\"refresh\">Обновить</button>"),
        """const d = HyperWidgets.device;
HyperWidgets.widget.setText('d', d.getTime().date);
HyperWidgets.widget.setText('b', 'Заряд ' + d.getBattery().level + '%');
HyperWidgets.widget.setText('m', d.getModel() + ', Android ' + d.getAndroidVersion());""")
)
