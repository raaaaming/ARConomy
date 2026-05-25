package kr.raaaaming.arconomy.internal

interface ReloadExecutor {
    fun executeAsync(onSuccess: () -> Unit, onFailure: (String) -> Unit)
}
