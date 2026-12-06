package com.docsmooth.thumbstitch.persistence

import android.content.res.AssetManager
import com.docsmooth.thumbstitch.domain.Pattern
import java.io.IOException

class BuiltInPatterns(private val assets: AssetManager) {
    fun loadHeart(): Pattern = load("patterns/heart.json")
    fun loadSmallCow(): Pattern = load("patterns/charlotte-grandma-cow-small.json")
    fun loadLargeCow(): Pattern = load("patterns/charlotte-grandma-cow-big.json")

    private fun load(path: String): Pattern {
        try {
            return assets.open(path).bufferedReader(Charsets.UTF_8).use(PatternParser::parse)
        } catch (e: IOException) {
            throw InvalidPatternException("Unable to read asset $path: ${e.message}", e)
        } catch (e: InvalidPatternException) {
            throw InvalidPatternException("Invalid asset $path: ${e.message}", e)
        }
    }
}
