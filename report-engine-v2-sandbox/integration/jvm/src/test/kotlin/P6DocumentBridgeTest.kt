package com.mohammedsamir.halaqati.reportspike.integration

import com.mohammedsamir.halaqati.domain.report.v2.MinimalJsonParser
import com.mohammedsamir.halaqati.documents.reports.v2.export.*
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Actual artifact readback, independent expected values from pinned DocumentModel. */
@Suppress("UNCHECKED_CAST")
class P6DocumentBridgeTest {
    private fun obj(v:Any?)=v as Map<String,Any?>
    private fun list(v:Any?)=v as List<Any?>
    private fun read(env:String)=obj(MinimalJsonParser(File(checkNotNull(System.getenv(env))).readText()).parse())
    private fun zip(bytes:ByteArray):Map<String,ByteArray> {
        val result=linkedMapOf<String,ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z -> while(true){val e=z.nextEntry?:break;check(result.put(e.name,z.readBytes())==null);z.closeEntry()} }
        return result
    }
    private fun xml(bytes:ByteArray):Element {
        val f=DocumentBuilderFactory.newInstance();f.isNamespaceAware=true
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true)
        f.setFeature("http://xml.org/sax/features/external-general-entities",false)
        f.setFeature("http://xml.org/sax/features/external-parameter-entities",false)
        f.isExpandEntityReferences=false
        return f.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }
    private fun nodes(e:Element,name:String):List<Element> {
        val n=e.getElementsByTagNameNS("*",name);return (0 until n.length).map{n.item(it) as Element}
    }
    private fun value(c:Map<String,Any?>,excel:Boolean):String=when(c["kind"]) {
        "integer","text" -> c["value"].toString()
        "decimal" -> if(excel)c["value"].toString() else c["display"].toString()+((c["unit"] as? String)?.takeIf{it.isNotBlank()}?.let{" "+it}?:"")
        "date","datetime","range" -> c["display"].toString()
        "boolean" -> if(c["value"]==true)"نعم" else "لا"
        "missing" -> "غير متاح ("+c["reason"]+")"
        else -> error("UNSUPPORTED_CELL")
    }
    private fun expected(t:Map<String,Any?>,excel:Boolean):List<List<String>> {
        val cols=list(t["columns"]).map(::obj)
        val head=cols.map{it["label"].toString()+((it["unit"] as? String)?.takeIf{x->x.isNotBlank()}?.let{x->" ("+x+")"}?:"")}
        val rows=(list(t["rows"])+(t["summaryRows"] as? List<*> ?: emptyList<Any>())).map{r->val cells=obj(obj(r)["cells"]);cols.map{value(obj(cells[it["id"]]),excel)}}
        return listOf(head)+rows
    }
    @Test fun pinned18FamilyTablesSurviveActualXlsxAndDocx() {
        val models=read("INTEGRATION_MODELS");val snapshots=obj(read("INTEGRATION_GOLDEN")["positiveSnapshots"])
        var families=0;var tablesCount=0;var cells=0
        for((family,raw) in models){
            val m=obj(raw);val s=obj(snapshots[family])
            if(family=="guardian"){assertThrows(IllegalArgumentException::class.java){SyntheticP6Bridge.adapt(m,s)};continue}
            val plan=SyntheticP6Bridge.adapt(m,s)
            assertFalse(plan.official);assertFalse(plan.csvFullDocument);assertTrue(plan.table.provenance.requiresDraftWatermark)
            val tables=list(m["sections"]).map(::obj).mapNotNull{t->when(t["kind"]){"table"->t;"chart"->obj(t["fallbackTable"]);else->null}}
            assertEquals(tables.map{it["id"]},plan.tableIds)
            val x=XlsxStreamingWriterV2.export(plan.table);val d=DocxStreamingWriterV2.export(plan.table)
            assertTrue(x.manifest.includesAllRows);assertTrue(d.manifest.includesAllRows)
            val xfiles=zip(x.bytes);val doc=xml(zip(d.bytes).getValue("word/document.xml"));val docTables=nodes(doc,"tbl")
            assertEquals(tables.size+if(plan.table.signatureLabels.isEmpty())0 else 1,docTables.size)
            for((i,t) in tables.withIndex()){
                val sheet=xml(xfiles.getValue("xl/worksheets/sheet"+(if(i==0)1 else i+2)+".xml"))
                val excelRows=nodes(sheet,"row").map{r->nodes(r,"c").map{it.textContent}}
                assertEquals("$family xlsx table ${t["id"]}",expected(t,true),excelRows)
                val wordRows=nodes(docTables[i],"tr").map{r->nodes(r,"tc").map{c->nodes(c,"t").joinToString(""){it.textContent}}}
                assertEquals("$family docx table ${t["id"]}",expected(t,false),wordRows)
                tablesCount++;cells+=expected(t,true).drop(1).sumOf{it.size}
            }
            assertTrue(zip(x.bytes).containsKey("xl/worksheets/sheet2.xml"))
            families++
        }
        assertEquals(18,families)
        println("PASS actual XLSX/DOCX table readback: families=$families tables=$tablesCount dataCells=$cells; guardian blocked; metadata/formatting/full-document acceptance pending")
    }
}
