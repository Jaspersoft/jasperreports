/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2026 Actian Corporation, a division of HCL Software. All rights reserved.
 * https://www.jaspersoft.com
 *
 * Unless you have purchased a commercial license agreement from Actian,
 * the following license terms apply:
 *
 * This program is part of JasperReports.
 *
 * JasperReports is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * JasperReports is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with JasperReports. If not, see <https://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.pdf.classic.producer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.lowagie.text.pdf.PdfAnnotation;
import com.lowagie.text.pdf.PdfArray;
import com.lowagie.text.pdf.PdfDictionary;
import com.lowagie.text.pdf.PdfIndirectReference;
import com.lowagie.text.pdf.PdfName;
import com.lowagie.text.pdf.PdfNumber;
import com.lowagie.text.pdf.PdfNumberTree;
import com.lowagie.text.pdf.PdfObject;
import com.lowagie.text.pdf.PdfStructureElement;
import com.lowagie.text.pdf.PdfStructureTreeRoot;
import com.lowagie.text.pdf.PdfWriter;

/**
 * Extension of {@link PdfStructureTreeRoot} that supports annotation
 * /StructParent entries in the ParentTree.
 *
 * For annotations with /StructParent (singular), the ParentTree value
 * must be a direct reference to the StructElem, not an array (which is
 * used for page /StructParents entries). This subclass overrides
 * {@link #buildTree()} to handle both types of entries correctly.
 *
 * Annotation /StructParent keys are assigned at build time to avoid
 * collisions with page /StructParents values (which are assigned by
 * OpenPDF using page indices 0, 1, 2, ...).
 *
 * <p>
 * This class relies on OpenPDF members (the {@link PdfStructureTreeRoot} constructor and
 * {@code buildTree()}, and {@link PdfWriter#setStructureTreeRoot(PdfStructureTreeRoot)}) that are
 * only accessible in the Jaspersoft build of OpenPDF. It must therefore only be loaded and used
 * when {@link ClassicPdfUtils#isCustomStructureTreeRootSupported()} returns {@code true}; with stock
 * OpenPDF the exporter falls back to the default structure tree root and skips the annotation
 * /StructParent tagging.
 * </p>
 */
public class StandardPdfStructureTreeRoot extends PdfStructureTreeRoot
{

	private final List<AnnotationParent> annotationParents = new ArrayList<>();

	StandardPdfStructureTreeRoot(PdfWriter writer)
	{
		super(writer);
	}

	/**
	 * Installs this extended tree root into the given PdfWriter,
	 * replacing the default PdfStructureTreeRoot.
	 * Must be called before any structure elements are created.
	 *
	 * @param writer the PdfWriter to install into
	 * @return the installed PdfStructureTreeRootUtil instance
	 */
	public static StandardPdfStructureTreeRoot install(PdfWriter writer)
	{
		StandardPdfStructureTreeRoot root = new StandardPdfStructureTreeRoot(writer);
		writer.setStructureTreeRoot(root);
		return root;
	}

	/**
	 * Registers an annotation for /StructParent assignment.
	 * The actual ParentTree key is assigned later in {@link #buildTree()}
	 * to avoid collisions with page /StructParents values.
	 *
	 * @param annotation the annotation dictionary (its /StructParent will be set at build time)
	 * @param structElemReference the indirect reference to the StructElem
	 */
	public void addAnnotationParent(PdfAnnotation annotation, PdfIndirectReference structElemReference)
	{
		annotationParents.add(new AnnotationParent(annotation, structElemReference));
	}

	@Override
	protected void buildTree() throws IOException
	{
		PdfWriter writer = getWriter();

		Map<Integer, PdfArray> parentTree;
		try
		{
			java.lang.reflect.Field parentTreeField = PdfStructureTreeRoot.class.getDeclaredField("parentTree");
			parentTreeField.setAccessible(true);
			@SuppressWarnings("unchecked")
			Map<Integer, PdfArray> pt = (Map<Integer, PdfArray>) parentTreeField.get(this);
			parentTree = pt;
		}
		catch (ReflectiveOperationException e)
		{
			throw new RuntimeException("Failed to access PdfStructureTreeRoot.parentTree", e);
		}

		Map<Integer, PdfIndirectReference> numTree = new HashMap<>();

		// Page-level entries: each value is a PdfArray of StructElem references
		int maxPageKey = -1;
		for (Map.Entry<Integer, PdfArray> entry : parentTree.entrySet())
		{
			numTree.put(entry.getKey(), writer.addToBody(entry.getValue()).getIndirectReference());
			if (entry.getKey() > maxPageKey)
			{
				maxPageKey = entry.getKey();
			}
		}

		// Annotation-level entries: assign keys starting after all page keys
		// to avoid collisions with page StructParents values (0, 1, 2, ...).
		// Annotations have already been written as part of their pages,
		// so we re-write them with the updated StructParent value.
		int nextKey = maxPageKey + 1;
		for (AnnotationParent ap : annotationParents)
		{
			ap.annotation.put(PdfName.STRUCTPARENT, new PdfNumber(nextKey));
			writer.addToBody(ap.annotation, ap.annotation.getIndirectReference());
			numTree.put(nextKey, ap.structElemReference);
			nextKey++;
		}

		PdfDictionary dicTree = PdfNumberTree.writeTree(numTree, writer);
		if (dicTree != null)
		{
			put(PdfName.PARENTTREE, writer.addToBody(dicTree).getIndirectReference());
		}

		nodeProcess(this, getReference(), writer);
	}

	private void nodeProcess(PdfDictionary dictionary, PdfIndirectReference reference, PdfWriter writer)
			throws IOException
	{
		PdfObject obj = dictionary.get(PdfName.K);
		if (obj != null && obj.isArray() && !((PdfArray) obj).getElements().isEmpty()
				&& !((PdfArray) obj).getElements().get(0).isNumber())
		{
			PdfArray ar = (PdfArray) obj;
			for (int k = 0; k < ar.size(); ++k)
			{
				PdfObject element = ar.getDirectObject(k);
				if (element instanceof PdfStructureElement)
				{
					PdfStructureElement e = (PdfStructureElement) element;
					ar.set(k, e.getReference());
					nodeProcess(e, e.getReference(), writer);
				}
			}
		}
		if (reference != null)
		{
			writer.addToBody(dictionary, reference);
		}
	}

	private static class AnnotationParent
	{
		final PdfAnnotation annotation;
		final PdfIndirectReference structElemReference;

		AnnotationParent(PdfAnnotation annotation, PdfIndirectReference structElemReference)
		{
			this.annotation = annotation;
			this.structElemReference = structElemReference;
		}
	}

}
