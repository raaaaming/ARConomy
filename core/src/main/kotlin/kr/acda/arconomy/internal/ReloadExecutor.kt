package kr.acda.arconomy.internal

interface ReloadExecutor {
    fun executeAsync(onSuccess: () -> Unit, onFailure: (String) -> Unit)
}
