// Локальный dev-сервер: панель живёт по секретному пути, а webpack про
// него не знает и отвечает «Cannot GET». Отдаём index.html на любой путь.
config.devServer = config.devServer || {};
config.devServer.historyApiFallback = true;
