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
package net.sf.jasperreports.barbecue;

import java.awt.Graphics2D;
import java.awt.geom.Dimension2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRRuntimeException;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.util.ContextClassLoaderObjectInputStream;
import net.sf.jasperreports.engine.util.DeserializationClassFilter;
import net.sf.jasperreports.renderers.DimensionRenderable;
import net.sf.jasperreports.renderers.Graphics2DRenderable;

/**
 * Tests the serialization of barbecue renderers, and that renderers serialized with the deprecated
 * {@link BarbecueRendererImpl} can only be deserialized when the legacy classes are whitelisted.
 */
@SuppressWarnings("deprecation")
public class BarbecueRendererSerializationTest
{

	/**
	 * The whitelist that needs to be configured to deserialize {@link BarbecueRendererImpl} instances,
	 * as documented for users that need to read old prints.
	 */
	private static final String LEGACY_WHITELIST =
			"net.sf.jasperreports.barbecue.BarbecueRendererImpl,"
			+ "net.sourceforge.barbecue.Barcode,net.sourceforge.barbecue.**.*Barcode,"
			+ "java.awt.Component,java.awt.Container,java.awt.ComponentOrientation,java.awt.Dimension,"
			+ "javax.swing.JComponent,javax.swing.event.EventListenerList,"
			+ "java.beans.PropertyChangeSupport,java.beans.VetoableChangeSupport";

	// DeserializationClassFilter.EXCEPTION_MESSAGE_KEY_CLASS_NOT_VISIBLE, which is private
	private static final String CLASS_NOT_VISIBLE_MESSAGE_KEY = "deserialization.class.not.visible";

	private static final String[] TYPES = {
			"2of7", "3of9", "Bookland", "Codabar", "Code128", "Code128A", "Code128B", "Code128C",
			"Code39", "Code39 (Extended)", "EAN128", "EAN13", "GlobalTradeItemNumber", "Int2of5",
			"Monarch", "NW7", "PDF417", "PostNet", "RandomWeightUPCA", "SCC14ShippingCode",
			"ShipmentIdentificationNumber", "SSCC18", "Std2of5", "UCC128", "UPCA", "USD3", "USD4", "USPS"};

	private static final String[] CODES = {"123456789012", "1234567890", "12345678901", "1234567890123",
			"12345678901234567", "0123456789"};

	private static final String[] APPLICATION_IDENTIFIERS = {null, "00", "01"};

	/**
	 * Types whose legacy renderer could never be serialized, because the barcode holds
	 * a non serializable net.sourceforge.barbecue.twod.pdf417.PDF417Module.
	 * No old prints containing them can exist, so there is nothing to deserialize.
	 */
	private static final Set<String> LEGACY_NOT_SERIALIZABLE = new HashSet<>(Arrays.asList(
			"PDF417"));

	/**
	 * Types whose legacy renderer could not be serialized once the barcode was sized:
	 * besides the {@link #LEGACY_NOT_SERIALIZABLE} ones, the Code 128 based barcodes,
	 * which keep a non serializable net.sourceforge.barbecue.linear.code128.CharBuffer after sizing.
	 */
	private static final Set<String> LEGACY_SIZED_NOT_SERIALIZABLE = new HashSet<>(Arrays.asList(
			"PDF417", "Code128", "Code128A", "Code128B", "Code128C", "EAN128", "GlobalTradeItemNumber",
			"SCC14ShippingCode", "ShipmentIdentificationNumber", "SSCC18", "UCC128", "USPS"));

	private static Object[][] typesExcept(Set<String> excluded)
	{
		List<Object[]> data = new ArrayList<>();
		for (String type : TYPES)
		{
			if (!excluded.contains(type))
			{
				data.add(new Object[] {type});
			}
		}
		return data.toArray(new Object[data.size()][]);
	}

	@DataProvider
	public Object[][] barcodeTypes()
	{
		return typesExcept(Collections.emptySet());
	}

	@DataProvider
	public Object[][] legacySerializableTypes()
	{
		return typesExcept(LEGACY_NOT_SERIALIZABLE);
	}

	@DataProvider
	public Object[][] legacySizedSerializableTypes()
	{
		return typesExcept(LEGACY_SIZED_NOT_SERIALIZABLE);
	}

	@DataProvider
	public Object[][] legacyNotSerializableTypes()
	{
		List<Object[]> data = new ArrayList<>();
		for (String type : TYPES)
		{
			if (LEGACY_NOT_SERIALIZABLE.contains(type))
			{
				data.add(new Object[] {type, false});
			}
			if (LEGACY_SIZED_NOT_SERIALIZABLE.contains(type))
			{
				data.add(new Object[] {type, true});
			}
		}
		return data.toArray(new Object[data.size()][]);
	}

	/**
	 * Finds a code that is valid for the barcode type.
	 */
	private static BarcodeInfo createBarcodeInfo(String type)
	{
		List<Exception> errors = new ArrayList<>();
		for (String applicationIdentifier : APPLICATION_IDENTIFIERS)
		{
			for (String code : CODES)
			{
				BarcodeInfo barcodeInfo = new BarcodeInfo();
				barcodeInfo.setType(type);
				barcodeInfo.setCode(code);
				barcodeInfo.setApplicationIdentifier(applicationIdentifier);
				barcodeInfo.setDrawText(true);
				try
				{
					BarcodeProviders.createBarcode(barcodeInfo);
					return barcodeInfo;
				}
				catch (RuntimeException e)
				{
					errors.add(e);
				}
			}
		}
		throw new AssertionError("Could not create barcode of type " + type + ": " + errors);
	}

	private static byte[] serialize(Object object) throws IOException
	{
		ByteArrayOutputStream bytesOut = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytesOut))
		{
			out.writeObject(object);
		}
		return bytesOut.toByteArray();
	}

	private static BarbecueRendererImpl createLegacyRenderer(JasperReportsContext jasperReportsContext, String type, boolean sized)
	{
		BarbecueRendererImpl renderer = new BarbecueRendererImpl(BarcodeProviders.createBarcode(createBarcodeInfo(type)));
		renderer.setRotation(RotationEnum.RIGHT);
		if (sized)
		{
			renderer.getDimension(jasperReportsContext);
		}
		return renderer;
	}

	private static Object deserialize(JasperReportsContext jasperReportsContext, byte[] data)
			throws IOException, ClassNotFoundException
	{
		try (ContextClassLoaderObjectInputStream in = new ContextClassLoaderObjectInputStream(
				jasperReportsContext, new ByteArrayInputStream(data)))
		{
			return in.readObject();
		}
	}

	private static <R extends Graphics2DRenderable & DimensionRenderable> void assertRenders(
			JasperReportsContext jasperReportsContext, Dimension2D expectedDimension, R renderer) throws JRException
	{
		Dimension2D dimension = renderer.getDimension(jasperReportsContext);
		assert dimension.equals(expectedDimension) : dimension + " differs from " + expectedDimension;

		BufferedImage image = new BufferedImage(
				(int) Math.ceil(dimension.getWidth()), (int) Math.ceil(dimension.getHeight()), BufferedImage.TYPE_INT_RGB);
		Graphics2D grx = image.createGraphics();
		try
		{
			renderer.render(jasperReportsContext, grx, new Rectangle2D.Double(0, 0, dimension.getWidth(), dimension.getHeight()));
		}
		finally
		{
			grx.dispose();
		}
	}

	@Test(dataProvider = "barcodeTypes")
	public void rendererRoundTrip(String type) throws IOException, ClassNotFoundException, JRException
	{
		JasperReportsContext jasperReportsContext = DefaultJasperReportsContext.getInstance();
		BarcodeInfo barcodeInfo = createBarcodeInfo(type);
		BarbecueBarcodeRenderer renderer = new BarbecueBarcodeRenderer(barcodeInfo);
		Dimension2D dimension = renderer.getDimension(jasperReportsContext);

		BarbecueBarcodeRenderer deserialized = (BarbecueBarcodeRenderer) deserialize(jasperReportsContext, serialize(renderer));

		assert deserialized.getId().equals(renderer.getId());
		assert deserialized.getBarcodeInfo().getCode().equals(barcodeInfo.getCode());
		assertRenders(jasperReportsContext, dimension, deserialized);
	}

	/**
	 * Checks that the types left out of the legacy renderer tests are exactly those that cannot be serialized.
	 */
	@Test(dataProvider = "legacyNotSerializableTypes")
	public void legacyRendererNotSerializable(String type, boolean sized) throws IOException
	{
		BarbecueRendererImpl renderer = createLegacyRenderer(DefaultJasperReportsContext.getInstance(), type, sized);
		try
		{
			serialize(renderer);
			assert false : "the legacy renderer serialized, remove " + type + " from the not serializable types";
		}
		catch (NotSerializableException e)
		{
			// expected
		}
	}

	@Test(dataProvider = "legacySerializableTypes")
	public void legacyRendererRejectedByDefault(String type) throws IOException, ClassNotFoundException
	{
		byte[] data = serialize(createLegacyRenderer(DefaultJasperReportsContext.getInstance(), type, false));

		try
		{
			deserialize(DefaultJasperReportsContext.getInstance(), data);
			assert false : "the legacy renderer should not be deserialized without whitelisting";
		}
		catch (JRRuntimeException e)
		{
			assert CLASS_NOT_VISIBLE_MESSAGE_KEY.equals(e.getMessageKey()) : e;
		}
	}

	/**
	 * Legacy renderer as serialized right after the report is filled.
	 */
	@Test(dataProvider = "legacySerializableTypes")
	public void legacyRendererWhitelisted(String type) throws IOException, ClassNotFoundException, JRException
	{
		assertLegacyRendererWhitelisted(type, false);
	}

	/**
	 * Legacy renderer as serialized after the barcode was sized, for instance when the report was exported.
	 * Sizing the barcode adds a java.awt.Dimension to the serialized object graph.
	 */
	@Test(dataProvider = "legacySizedSerializableTypes")
	public void legacySizedRendererWhitelisted(String type) throws IOException, ClassNotFoundException, JRException
	{
		assertLegacyRendererWhitelisted(type, true);
	}

	private void assertLegacyRendererWhitelisted(String type, boolean sized) throws IOException, ClassNotFoundException, JRException
	{
		SimpleJasperReportsContext jasperReportsContext = new SimpleJasperReportsContext();
		jasperReportsContext.setProperty(DeserializationClassFilter.PROPERTY_PREFIX_CLASS_WHITELIST + "legacy.barbecue",
				LEGACY_WHITELIST);

		BarbecueRendererImpl renderer = createLegacyRenderer(jasperReportsContext, type, sized);
		byte[] data = serialize(renderer);
		Dimension2D dimension = renderer.getDimension(jasperReportsContext);

		BarbecueRendererImpl deserialized = (BarbecueRendererImpl) deserialize(jasperReportsContext, data);

		assertRenders(jasperReportsContext, dimension, deserialized);
	}

}
