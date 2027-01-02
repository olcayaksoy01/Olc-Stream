package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileTest {
    private val child = Profile("0f8fad5b-d9cb-469f-a165-70867728950e", "Deniz", "😎", 2)

    @Test fun ilkProfilEskiDosyalariKullanir() {
        assertEquals("favoriler", Profile.first.file("favoriler"))
        assertEquals("profil-${child.id}-favoriler", child.file("favoriler"))
    }

    @Test fun ilkProfilHepVardirVeBozukKimlikAlinmaz() {
        assertEquals(listOf(Profile.first), Profile.complete(emptyList()))
        assertEquals(listOf(Profile.first, child), Profile.complete(listOf(child, child, child.copy(id = "../hesaplar"))))
        val renamed = Profile.first.copy(name = "Olcay")
        assertEquals(listOf(child, renamed), Profile.complete(listOf(child, renamed)))
    }
}
