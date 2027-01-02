package com.deadshot.ai.core.memory

import org.json.JSONArray
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedKnowledgeGraphTest {
    @Test
    fun addFactDeduplicatesNodesAndStoresEvidenceBackedEdges() = runBlocking {
        val persistence = MemoryGraphPersistence()
        val graph = EncryptedKnowledgeGraph(persistence)
        val digest = "a".repeat(64)

        val first = graph.addFact(
            subject = "DEADSHOT AI",
            relation = "uses",
            objectLabel = "Qwen Local Brain",
            sourceId = "doc-1",
            sourceName = "architecture.txt",
            sourceSha256 = digest
        )
        val second = graph.addFact(
            subject = "DEADSHOT AI",
            relation = "uses",
            objectLabel = "Qwen Local Brain",
            sourceId = "doc-1",
            sourceName = "architecture.txt",
            sourceSha256 = digest
        )

        val snapshot = graph.snapshot()
        assertEquals(first.id, second.id)
        assertEquals(2, snapshot.nodes.size)
        assertEquals(1, snapshot.edges.size)
        assertEquals("doc-1", snapshot.edges.single().sourceId)
        assertEquals(digest, snapshot.edges.single().sourceSha256)
    }

    @Test
    fun queryAndTraversalStayInsideOwnerScopeAndPreserveDirection() = runBlocking {
        val graph = EncryptedKnowledgeGraph(MemoryGraphPersistence())
        val digest = "b".repeat(64)
        val edge = graph.addFact(
            "NEXA", "delegates to", "ATLAS", "owner-note", "owner-note.txt", digest
        )
        graph.addFact(
            "ATLAS", "uses", "Local Brain", "owner-note", "owner-note.txt", digest
        )
        graph.addFact(
            "NEXA", "belongs to", "Project X", "project-file", "project.txt", digest,
            scope = RagDocumentScope.PROJECT,
            scopeId = "project-x"
        )

        val ownerMatches = graph.searchNodes("nexa")
        assertEquals(1, ownerMatches.size)
        assertEquals("NEXA", ownerMatches.single().label)

        val ownerEdges = graph.traverse(setOf(edge.fromNodeId), maxDepth = 2)
        assertEquals(2, ownerEdges.size)
        assertTrue(ownerEdges.all { it.scope == RagDocumentScope.OWNER })

        val projectMatches = graph.searchNodes(
            "NEXA",
            filter = KnowledgeGraphFilter(RagDocumentScope.PROJECT, "project-x")
        )
        assertEquals(1, projectMatches.size)
        assertEquals("NEXA", projectMatches.single().label)
    }

    @Test
    fun removingDocumentSourceDeletesOnlyItsEdgesAndOrphanNodes() = runBlocking {
        val graph = EncryptedKnowledgeGraph(MemoryGraphPersistence())
        val digestA = "c".repeat(64)
        val digestB = "d".repeat(64)
        graph.addFact("A", "links to", "B", "doc-a", "a.txt", digestA)
        graph.addFact("B", "links to", "C", "doc-b", "b.txt", digestB)

        assertEquals(1, graph.removeBySource("doc-a"))
        val snapshot = graph.snapshot()
        assertEquals(1, snapshot.edges.size)
        assertEquals(setOf("B", "C"), snapshot.nodes.map { it.label }.toSet())
        assertEquals("doc-b", snapshot.edges.single().sourceId)
    }

    @Test
    fun contextIncludesSourceAndHashRatherThanInventingUnattributedFacts() = runBlocking {
        val graph = EncryptedKnowledgeGraph(MemoryGraphPersistence())
        graph.addFact(
            "DEADSHOT AI", "runs on", "Android",
            "manual-1", "release-notes.md", "e".repeat(64)
        )
        val context = graph.contextFor("Android DEADSHOT")
        assertTrue(context.contains("DEADSHOT AI --runs on--> Android"))
        assertTrue(context.contains("source=release-notes.md"))
        assertTrue(context.contains("e".repeat(16)))
        assertTrue(graph.contextFor("unmatched concept").isEmpty())
    }

    @Test
    fun extractorAcceptsExplicitEnglishAndBengaliRelationsOnly() {
        val facts = KnowledgeGraphFactExtractor.extract(
            "DEADSHOT AI uses Qwen Local Brain. " +
                "লোকাল ব্রেন নির্ভর করে উপলব্ধ RAM এর উপর। " +
                "This sentence has no stored relationship."
        )
        assertEquals(2, facts.size)
        assertTrue(facts.any { it.subject == "DEADSHOT AI" && it.relation.equals("uses", true) })
        assertTrue(facts.any { it.subject == "লোকাল ব্রেন" && it.relation == "নির্ভর করে" })
    }

    @Test
    fun extractorDoesNotTurnNegatedStatementsIntoPositiveEdges() {
        val facts = KnowledgeGraphFactExtractor.extract(
            "DEADSHOT AI is not a cloud service. " +
                "লোকাল ব্রেন হলো ক্লাউড নয়। " +
                "This sentence has no stored relationship."
        )
        assertTrue(facts.isEmpty())
    }

    @Test
    fun extractorDoesNotTreatBengaliNounNamAsNegation() {
        val facts = KnowledgeGraphFactExtractor.extract("প্রজেক্টের নাম হলো DEADSHOT AI।")
        assertEquals(1, facts.size)
        assertEquals("প্রজেক্টের নাম", facts.single().subject)
        assertEquals("DEADSHOT AI", facts.single().objectLabel)
    }

    private class MemoryGraphPersistence : KnowledgeGraphPersistence {
        private var json = "[]"
        override fun load(): JSONArray = JSONArray(json)
        override fun save(records: JSONArray) {
            json = records.toString()
        }
    }
}
