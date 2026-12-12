package app.tiho.health

// Only fixed local copy is shown. Provider messages may contain private input.
class ApiFailure(status: Int, code: String, detail: String) : Exception() {
    private val region =
        code.startsWith("unsupported_country") ||
            detail.contains("country, region, or territory not supported", true)
    private val scope =
        code in setOf("insufficient_permissions", "missing_scope", "permission_denied") ||
            detail.contains("missing scopes", true) ||
            detail.contains("insufficient permissions", true)
    val canProbe = !region && (status == 401 || status == 403) && scope
    override val message =
        "OpenAI · HTTP $status\n" +
            when {
                region -> "OpenAI не обслуживает регион этого подключения. Замена ключа не поможет."
                code == "model_not_found" ->
                    "У проекта нет доступа к этой модели. Проверьте настройки проекта в OpenAI."
                scope ->
                    "Недостаточно прав. Проверьте доступ ключа к запрошенной операции и права проекта в OpenAI."
                code == "ip_not_authorized" -> "Адрес этой сети не разрешён для проекта OpenAI."
                status == 401 ->
                    "Проверьте ключ OpenAI и его принадлежность проекту. Возможно, ключ отозван."
                status == 403 ->
                    "Запрос отклонён. Проверьте доступ проекта, ограничения сети и доступность OpenAI в регионе. Сервер не уточнил причину."
                code in
                    setOf(
                        "insufficient_quota",
                        "credit_balance_exhausted",
                        "billing_hard_limit_reached",
                    ) -> "Проверьте баланс API и лимит расходов проекта OpenAI."
                status == 429 -> "Слишком много запросов. Повторите позже."
                else -> "Запрос не выполнен. Повторите позже."
            }
}
