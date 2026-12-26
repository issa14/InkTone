package com.inktone.infrastructure.parser

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor

/**
 * Déballe les conteneurs imbriqués sans fin que laissent des balises jamais refermées : l'extraction
 * est récursive et y épuiserait la pile. Seul le milieu de la chaîne disparaît ; les conteneurs du
 * haut gardent leur mise en page, et ceux du bas, les paragraphes, leur texte séparé.
 */
internal fun limitNesting(body: Element) {
    val excess = mutableListOf<Element>()
    // Hauteur du sous-arbre de chaque élément ouvert, connue à sa fermeture.
    val heights = ArrayDeque<Int>()
    NodeTraversor.traverse(
        object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                heights.addLast(0)
            }

            override fun tail(node: Node, depth: Int) {
                val height = heights.removeLast()
                if (heights.isNotEmpty()) heights[heights.lastIndex] = maxOf(heights.last(), height + 1)
                if (depth > MAX_OUTER_DEPTH && height > MAX_INNER_DEPTH && node is Element) excess += node
            }
        },
        body,
    )
    excess.forEach { it.unwrap() }
}

private const val MAX_OUTER_DEPTH = 60
private const val MAX_INNER_DEPTH = 40
