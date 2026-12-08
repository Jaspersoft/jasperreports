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
package net.sf.jasperreports.engine.fill.events;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.Stream.Builder;

import net.sf.jasperreports.engine.fill.JRFillContext;
import net.sf.jasperreports.engine.fill.events.ReportFillListenerProvider.ListenerConsumer;

/**
 * 
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public class FillEvents
{

	private final ListenerRegistry<ReportFillEvent> listeners;
	
	public FillEvents(JRFillContext fillContext)
	{
		this(fillContext, Collections.emptyList());
	}
	
	/**
	 * Creates the fill events for a report fill.
	 * 
	 * @param fillContext the fill context
	 * @param addedListeners listeners added for the fill, in addition to the ones produced by
	 * {@link ReportFillListenerProvider} extensions
	 */
	public FillEvents(JRFillContext fillContext, List<RegisteredListener<ReportFillEvent>> addedListeners)
	{
		List<RegisteredListener<ReportFillEvent>> fillListeners = new ArrayList<>(collectFillListeners(fillContext));
		fillListeners.addAll(addedListeners);
		this.listeners = fillListeners.isEmpty() ? null : new ListenerRegistry<>(fillListeners);
	}

	private List<RegisteredListener<ReportFillEvent>> collectFillListeners(JRFillContext fillContext)
	{
		List<ReportFillListenerProvider> providers = fillContext.getMasterFiller().getJasperReportsContext()
				.getExtensions(ReportFillListenerProvider.class);
		return providers.stream().flatMap(provider ->
		{
			Builder<RegisteredListener<ReportFillEvent>> builder = Stream.builder();
			provider.produce(fillContext, new ListenerConsumer()
			{
				@SuppressWarnings("unchecked")
				@Override
				public <T extends ReportFillEvent> void accept(Class<T> eventType, ReportEventListener<? super T> listener)
				{
					builder.accept(new RegisteredListener<ReportFillEvent>(eventType, 
							(ReportEventListener<ReportFillEvent>) listener));
				}
			});
			return builder.build();
		}).collect(Collectors.toList());
	}

	/**
	 * Determines whether any fill listeners have been registered.
	 * 
	 * @return whether there are fill listeners
	 */
	public boolean hasListeners()
	{
		return listeners != null;
	}

	public <T extends ReportFillEvent> void triggerEvent(Class<T> eventType, Supplier<T> eventSupplier)
	{
		if (listeners != null)
		{
			listeners.triggerEvent(eventType, eventSupplier);
		}
	}
}
