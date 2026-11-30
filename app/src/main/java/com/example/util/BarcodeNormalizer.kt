package com.example.util

object BarcodeNormalizer {

    fun normalize(raw: String): String =
        raw.trim().replace(Regex("[\\s\\-\\r\\n]+"), "")

    fun matches(a: String, b: String): Boolean {
        val normA = normalize(a)
        val normB = normalize(b)
        if (normA.isEmpty() || normB.isEmpty()) return false
        if (normA.equals(normB, ignoreCase = true)) return true

        val digitsA = normA.all { it.isDigit() }
        val digitsB = normB.all { it.isDigit() }
        if (digitsA && digitsB) {
            val strippedA = normA.trimStart('0')
            val strippedB = normB.trimStart('0')
            if (strippedA.isNotEmpty() && strippedA == strippedB) {
                return true
            }
        }
        return false
    }

    fun pickMatchedCandidate(
        candidates: List<String>,
        knownBarcodes: Collection<String>,
    ): String? {
        val normalized = candidates.map { normalize(it) }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return null
        return normalized.firstOrNull { candidate ->
            knownBarcodes.any { known -> matches(candidate, known) }
        }
    }
}
