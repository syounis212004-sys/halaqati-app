package com.mohammedsamir.halaqati.data
fun main() {
    val id = "11111111-2222-3333-4444-555555555555"
    check(DeepLinkRules.navigation("contest:$id") == DeepLinkRules.Destination("contests", contestId = id))
    check(DeepLinkRules.navigation("halaqati://contests/$id") == DeepLinkRules.Destination("contests", contestId = id))
    check(DeepLinkRules.navigation("contest:bad") == null)
    check(DeepLinkRules.navigation("halaqati://contests/$id/students") == null)
    check(DeepLinkRules.navigation("contests") == DeepLinkRules.Destination("contests"))
    check(DeepLinkRules.navigation("student:$id") == DeepLinkRules.Destination("profile", studentId = id))
    println("Competition deep link validation passed")
}
