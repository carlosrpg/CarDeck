package com.carlosrpg.cardeck.apps

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SearchTest {
    private val all = listOf("Calculadora", "Música", "Waze", "YouTube", "YouTube Music")
    private fun find(query: String, favourites: List<String> = emptyList()) = search(all, query, favourites, { it }, { it })

    @Test
    fun `accents, case and spaces around do not matter`() {
        assertThat(find(" MUSIC ")).containsExactly("Música", "YouTube Music").inOrder()
        assertThat(find("músi")).containsExactly("Música", "YouTube Music").inOrder()
        assertThat(find("xyz")).isEmpty()
    }

    @Test
    fun `the favourites come first, in their own order, and only if they are installed`() {
        assertThat(find("", listOf("YouTube", "gone", "Waze")))
            .containsExactly("YouTube", "Waze", "Calculadora", "Música", "YouTube Music").inOrder()
    }
}
