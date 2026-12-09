package com.infinitum.core.export

import com.infinitum.core.export.CsvExport.Cell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CsvExportTest {

    private fun t(v: String) = Cell.Text(v)

    @Test
    fun headerOnlyProducesHeaderAndTrailingBreak() {
        assertEquals("name,size\r\n", CsvExport.build(listOf("name", "size"), emptyList()))
    }

    @Test
    fun plainRowsUseCrlfAndTrailingBreak() {
        val csv = CsvExport.build(
            listOf("name", "size"),
            listOf(listOf(t("notes"), Cell.Number(12L)), listOf(t("photo"), Cell.Number(3400L))),
        )
        assertEquals("name,size\r\nnotes,12\r\nphoto,3400\r\n", csv)
    }

    @Test
    fun fieldsWithCommaQuoteOrNewlineAreQuotedAndQuotesDoubled() {
        assertEquals("\"a,b\"", CsvExport.escape(t("a,b")))
        assertEquals("\"say \"\"hi\"\"\"", CsvExport.escape(t("say \"hi\"")))
        assertEquals("\"line1\nline2\"", CsvExport.escape(t("line1\nline2")))
        assertEquals("\"x\r\ny\"", CsvExport.escape(t("x\r\ny")))
    }

    @Test
    fun plainTextIsNotQuoted() {
        assertEquals("hello world", CsvExport.escape(t("hello world")))
    }

    @Test
    fun formulaStartingCharactersAreNeutralised() {
        assertEquals("'=SUM(A1)", CsvExport.escape(t("=SUM(A1)")))
        assertEquals("'+cmd", CsvExport.escape(t("+cmd")))
        assertEquals("'-2+3", CsvExport.escape(t("-2+3")))
        assertEquals("'@SUM", CsvExport.escape(t("@SUM")))
    }

    @Test
    fun formulaGuardAlsoCoversTabAndCarriageReturn() {
        assertEquals("'\tx", CsvExport.escape(t("\tx")))
        assertEquals("\"'\rx\"", CsvExport.escape(t("\rx")))
    }

    @Test
    fun fullWidthFormulaStartersAreNeutralised() {
        assertEquals("'＝SUM(A1)", CsvExport.escape(t("＝SUM(A1)")))
        assertEquals("'＋1", CsvExport.escape(t("＋1")))
        assertEquals("'－1", CsvExport.escape(t("－1")))
        assertEquals("'＠x", CsvExport.escape(t("＠x")))
    }

    @Test
    fun guardInsideTheMiddleIsLeftAlone() {
        assertEquals("a=b", CsvExport.escape(t("a=b")))
        assertEquals("ok-name", CsvExport.escape(t("ok-name")))
    }

    @Test
    fun numbersAndFlagsAreNotGuarded() {
        assertEquals("-42", CsvExport.escape(Cell.Number(-42L)))
        assertEquals("true", CsvExport.escape(Cell.Flag(true)))
        assertEquals("false", CsvExport.escape(Cell.Flag(false)))
        assertEquals("", CsvExport.escape(Cell.Empty))
    }

    @Test
    fun controlCharactersAreRemovedButTabAndLineBreaksKept() {
        assertEquals("ab", CsvExport.escape(t("a\u0000b")))
        assertEquals("ab", CsvExport.escape(t("a\u001Bb")))
        assertEquals("ab", CsvExport.escape(t("a\u007Fb")))
        assertEquals("a\tb", CsvExport.escape(t("a\tb")))
    }

    @Test
    fun emptyTextCellIsEmpty() {
        assertEquals("", CsvExport.escape(t("")))
    }

    @Test
    fun headerIsEscapedToo() {
        val csv = CsvExport.build(listOf("name, full", "=cmd"), emptyList())
        assertEquals("\"name, full\",'=cmd\r\n", csv)
    }

    @Test
    fun rowWidthMustMatchHeader() {
        assertThrows(IllegalArgumentException::class.java) {
            CsvExport.build(listOf("a", "b"), listOf(listOf(t("only one"))))
        }
    }

    @Test
    fun emptyHeaderIsRefused() {
        assertThrows(IllegalArgumentException::class.java) {
            CsvExport.build(emptyList(), emptyList())
        }
    }

    @Test
    fun oversizedCellIsRefusedNotTruncated() {
        val big = "a".repeat(CsvExport.MAX_CELL_CHARS + 1)
        assertThrows(IllegalArgumentException::class.java) { CsvExport.escape(t(big)) }
    }

    @Test
    fun cellAtTheLimitIsAccepted() {
        val atLimit = "a".repeat(CsvExport.MAX_CELL_CHARS)
        assertEquals(CsvExport.MAX_CELL_CHARS, CsvExport.escape(t(atLimit)).length)
    }

    @Test
    fun tooManyRowsAreRefused() {
        val row = listOf<Cell>(Cell.Empty)
        val rows = List(CsvExport.MAX_ROWS + 1) { row }
        assertThrows(IllegalArgumentException::class.java) { CsvExport.build(listOf("x"), rows) }
    }

    @Test
    fun realWorldFileListRoundTripsShape() {
        val csv = CsvExport.build(
            listOf("name", "type", "bytes", "starred"),
            listOf(
                listOf(t("Q4, final.pdf"), t("file"), Cell.Number(2048L), Cell.Flag(true)),
                listOf(t("=HYPERLINK(\"http://x\")"), t("file"), Cell.Number(0L), Cell.Flag(false)),
                listOf(t("Photos"), t("folder"), Cell.Empty, Cell.Flag(false)),
            ),
        )
        val expected = "name,type,bytes,starred\r\n" +
            "\"Q4, final.pdf\",file,2048,true\r\n" +
            "\"'=HYPERLINK(\"\"http://x\"\")\",file,0,false\r\n" +
            "Photos,folder,,false\r\n"
        assertEquals(expected, csv)
    }

    @Test
    fun invisibleLeadingCharacterDoesNotHideAFormula() {
        assertEquals("'​=1+1", CsvExport.escape(t("​=1+1")))
        assertEquals("'﻿@SUM(A1)", CsvExport.escape(t("﻿@SUM(A1)")))
        // C1 control (NEL) is removed, then the guard sees '='.
        assertEquals("'=1+1", CsvExport.escape(t("=1+1")))
        // Zero-width joiners inside text (emoji sequences) are kept.
        assertEquals("a‍b", CsvExport.escape(t("a‍b")))
    }
}
