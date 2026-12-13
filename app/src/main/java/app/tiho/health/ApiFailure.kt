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
    val isAccessError = status in setOf(401,403,404,429)
    override val message =
        "OpenAI · HTTP $status\n" +
            when {
                region -> localText("OpenAI не обслуживает регион этого подключения. Замена ключа не поможет.", "OpenAI does not support the region of this connection. Changing keys will not help.")
                code == "model_not_found" ->
                    localText("У проекта нет доступа к этой модели. Проверьте настройки проекта в OpenAI.", "This project cannot access that model. Check your OpenAI project settings.")
                scope ->
                    localText("Недостаточно прав. Проверьте доступ ключа к запрошенной операции и права проекта в OpenAI.", "Check the key’s permissions for this operation and your OpenAI project permissions.")
                code == "ip_not_authorized" -> localText("Адрес этой сети не разрешён для проекта OpenAI.", "This network is not on your OpenAI project’s allowlist.")
                status == 401 ->
                    localText("Проверьте ключ OpenAI и его принадлежность проекту. Возможно, ключ отозван.", "Check your OpenAI key and project. The key may have been revoked.")
                status == 403 ->
                    localText("Запрос отклонён. Проверьте доступ проекта, ограничения сети и доступность OpenAI в регионе. Сервер не уточнил причину.", "OpenAI declined the request without specifying why. Check the project, network restrictions and service availability in this region.")
                code in
                    setOf(
                        "insufficient_quota",
                        "credit_balance_exhausted",
                        "billing_hard_limit_reached",
                    ) -> localText("Проверьте баланс API и лимит расходов проекта OpenAI.", "Check your OpenAI API balance and project spending limit.")
                status == 429 -> localText("Слишком много запросов. Повторите позже.", "Too many requests. Try later.")
                else -> localText("Запрос не выполнен. Повторите позже.", "Request failed. Try later.")
            }
}
