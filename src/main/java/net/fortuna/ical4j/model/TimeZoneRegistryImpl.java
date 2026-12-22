/**
 * Copyright (c) 2012, Ben Fortuna
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  o Redistributions of source code must retain the above copyright
 * notice, this list of conditions and the following disclaimer.
 *
 *  o Redistributions in binary form must reproduce the above copyright
 * notice, this list of conditions and the following disclaimer in the
 * documentation and/or other materials provided with the distribution.
 *
 *  o Neither the name of Ben Fortuna nor the names of any other contributors
 * may be used to endorse or promote products derived from this software
 * without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.fortuna.ical4j.model;

import net.fortuna.ical4j.data.ParserException;
import net.fortuna.ical4j.util.CompatibilityHints;
import net.fortuna.ical4j.util.Configurator;
import net.fortuna.ical4j.util.ResourceLoader;
import org.apache.commons.lang3.Validate;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * $Id$
 * <p/>
 * Created on 18/09/2005
 * <p/>
 * The default implementation of a <code>TimeZoneRegistry</code>. This implementation will search the classpath for
 * applicable VTimeZone definitions used to back the provided TimeZone instances.
 * <p>
 * Each registered definition normally gets {@link java.time.zone.ZoneRules} built from its own observances and
 * a synthetic zone id resolved by {@link ZoneRulesProviderImpl}, so date-times follow that definition exactly.
 * <p>
 * <b>Fallback mode.</b> Some platforms do not allow a custom {@link java.time.zone.ZoneRulesProvider} to be
 * installed. Android, for example, blocks its constructor and
 * {@link java.time.zone.ZoneRulesProvider#registerProvider} as hidden APIs. There
 * ({@link ZoneRulesProviderImpl#isAvailable()} is false) definitions are still registered and returned by
 * {@link #getTimeZone(String)}, but no zone rules are built from them. Instead a TZID resolves as if no definition
 * were registered, via {@link TimeZoneRegistry#getGlobalZoneId(String)}: an Olson id directly, or a name mapped by
 * the timezone alias tables, including Microsoft/Windows zone names. <em>A definition's own rules are therefore
 * not applied in fallback mode</em>; a VTIMEZONE whose rules differ from the platform zone of the same name uses the
 * platform's rules. A TZID with no platform equivalent is handled like any unresolvable TZID: an exception, or
 * the TZID is ignored under relaxed validation.
 * <p>
 * <b>Degenerate definitions.</b> A registered VTIMEZONE with no STANDARD or DAYLIGHT observance is retained in the
 * same way: the definition is available from {@link #getTimeZone(String)} but no zone rules are built, and its TZID
 * resolves via {@link TimeZoneRegistry#getGlobalZoneId(String)}. A definition whose observances cannot be turned into
 * zone rules (for example an observance without DTSTART) is treated the same way when
 * {@link CompatibilityHints#KEY_RELAXED_PARSING} or {@link CompatibilityHints#KEY_RELAXED_VALIDATION} is enabled;
 * otherwise registration fails with an {@link IllegalArgumentException} naming the TZID. Structural problems with
 * a definition are reported by {@link net.fortuna.ical4j.model.component.VTimeZone#validate()} in either case.
 * <p>
 * <b>Zone id limits.</b> The synthetic zone ids come from a pool shared by every registry in the JVM (see
 * {@link ZoneRulesProviderImpl}). Registering a TZID that this registry already holds replaces its rules under the
 * zone id it already has, rather than taking another one. A registry takes at most
 * {@value #KEY_MAX_ZONE_IDS} zone ids (default {@value #DEFAULT_MAX_ZONE_IDS}). A definition registered once that
 * limit is reached, or once the shared pool is empty, is retained without zone rules as described above, so that
 * a single calendar cannot use up the pool for every other registry in the JVM.
 *
 * @author Ben Fortuna
 */
public class TimeZoneRegistryImpl implements TimeZoneRegistry {

    /**
     * Configuration key for the maximum number of synthetic zone ids a single registry may take from the pool
     * shared by every registry in the JVM.
     */
    public static final String KEY_MAX_ZONE_IDS = "net.fortuna.ical4j.timezone.id.registry.max";

    /**
     * The default for {@link #KEY_MAX_ZONE_IDS}.
     */
    public static final int DEFAULT_MAX_ZONE_IDS = 100;

    private static final String DEFAULT_RESOURCE_PREFIX = "zoneinfo/";

    private static final Pattern TZ_ID_SUFFIX = Pattern.compile("(?<=/)[^/]*/[^/]*$");

    private static final Map<String, TimeZone> DEFAULT_TIMEZONES = new ConcurrentHashMap<>();

    private static final Properties ALIASES = new Properties();

    static {
        // load default tz aliases..
        for (var aliasResource : Arrays.asList("net/fortuna/ical4j/model/tz.alias",
                "net/fortuna/ical4j/transform/compliance/msTimezoneNames",
                "net/fortuna/ical4j/transform/compliance/msTimezoneIds")) {

            try (var aliasInputStream = ResourceLoader.getResourceAsStream(aliasResource);
                 var reader = new InputStreamReader(aliasInputStream, StandardCharsets.UTF_8)) {
                ALIASES.load(reader);
            } catch (IOException | NullPointerException e) {
                LoggerFactory.getLogger(TimeZoneRegistryImpl.class).warn(
                        "Error loading timezone aliases: {}", e.getMessage());
            }
        }

        // load custom tz aliases..
        try (var aliasInputStream = ResourceLoader.getResourceAsStream("tz.alias");
             var reader = new InputStreamReader(aliasInputStream, StandardCharsets.UTF_8)) {
            ALIASES.load(reader);
        } catch (IOException | NullPointerException e) {
            LoggerFactory.getLogger(TimeZoneRegistryImpl.class).debug(
                    "No custom timezone aliases: {}", e.getMessage());
        }

        for (var alias : ALIASES.stringPropertyNames()) {
            TimeZoneRegistry.ZONE_ALIASES.put(alias, ALIASES.getProperty(alias));
        }

    }

    private final TimeZoneLoader timeZoneLoader;

    private final Map<String, TimeZone> timezones;

    private final Map<String, ZoneRules> zoneRules;

    private final Map<String, String> zoneIds;

    private final boolean lenientTzResolution;

    private final boolean zoneRulesProviderAvailable;

    private final int maxZoneIds = Configurator.getIntProperty(KEY_MAX_ZONE_IDS).orElse(DEFAULT_MAX_ZONE_IDS);

    /**
     * Default constructor.
     */
    public TimeZoneRegistryImpl() {
        this(DEFAULT_RESOURCE_PREFIX, CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING));
    }

    /**
     * Creates a new instance using the specified resource prefix.
     *
     * @param resourcePrefix a prefix prepended to classpath resource lookups for default timezones
     */
    public TimeZoneRegistryImpl(final String resourcePrefix) {
        this(resourcePrefix, CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING));
    }

    public TimeZoneRegistryImpl(final String resourcePrefix, boolean lenientTzResolution) {
        this(resourcePrefix, lenientTzResolution, ZoneRulesProviderImpl.isAvailable());
    }

    /**
     * @param zoneRulesProviderAvailable false to run in fallback mode, as on a platform where the custom
     *                                   {@link java.time.zone.ZoneRulesProvider} cannot be installed
     */
    TimeZoneRegistryImpl(final String resourcePrefix, boolean lenientTzResolution,
                         boolean zoneRulesProviderAvailable) {
        this.timeZoneLoader = TimeZoneLoader.getInstance(resourcePrefix);
        timezones = new ConcurrentHashMap<>();
        zoneRules = new ConcurrentHashMap<>();
        zoneIds = new ConcurrentHashMap<>();
        this.lenientTzResolution = lenientTzResolution;
        this.zoneRulesProviderAvailable = zoneRulesProviderAvailable;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void register(final TimeZone timezone) {
        // for now we only apply updates to included definitions by default..
        register(timezone, false);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final void register(final TimeZone timezone, boolean update) {
        var registered = timezone;
        if (update) {
            try {
                // load any available updates for the timezone..
                final var updated = timeZoneLoader.loadVTimeZone(timezone.getID());
                if (updated != null) {
                    registered = new TimeZone(updated);
                }
            } catch (IOException | ParserException e) {
                var log = LoggerFactory.getLogger(TimeZoneRegistryImpl.class);
                log.warn("Error occurred loading VTimeZone", e);
            }
        }
        timezones.put(timezone.getID(), registered);

        if (!zoneRulesProviderAvailable) {
            // fallback mode: no provider can resolve a synthetic zone id, so keep the definition only and
            // let TZIDs resolve to platform zones via TimeZoneRegistry.getGlobalZoneId
            return;
        }

        // RFC 5545 §3.6.5 requires at least one observance, but a definition without any has nothing to build
        // zone rules from. It is kept so getTimeZone(id) and calendar output still see it, and TZIDs referencing
        // it resolve through TimeZoneRegistry.getGlobalZoneId instead (see TzId.toZoneId) - issue #531..
        var vTimeZone = registered.getVTimeZone();
        if (vTimeZone.getObservances().isEmpty()) {
            LoggerFactory.getLogger(TimeZoneRegistryImpl.class).warn(
                    "VTIMEZONE [{}] has no STANDARD or DAYLIGHT observance; definition retained without zone rules",
                    timezone.getID());
            return;
        }

        // a new TZID beyond the registry limit gets no zone rules (see allocateGlobalId), so don't pay for building
        // them. The limit is checked again when the zone id is allocated below..
        synchronized (zoneIds) {
            if (findGlobalId(timezone.getID()) == null && zoneIds.size() >= maxZoneIds) {
                LoggerFactory.getLogger(TimeZoneRegistryImpl.class).warn(
                        "Registry limit of {} zone ids ({}) reached; VTIMEZONE [{}] retained without zone rules",
                        maxZoneIds, KEY_MAX_ZONE_IDS, timezone.getID());
                return;
            }
        }

        // use latest timezone definition to build zone rules..
        ZoneRules newZoneRules;
        try {
            newZoneRules = new ZoneRulesBuilder().vTimeZone(vTimeZone).build();
        } catch (RuntimeException e) {
            // e.g. an observance without DTSTART (issues #847, #750). Under relaxed parsing or validation keep the
            // definition without zone rules, as above; otherwise fail fast but name the offending definition..
            if (CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING)
                    || CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION)) {
                LoggerFactory.getLogger(TimeZoneRegistryImpl.class).warn(
                        "Unable to build zone rules for VTIMEZONE [{}]: {}; definition retained without zone rules",
                        timezone.getID(), e.getMessage());
                return;
            }
            throw new IllegalArgumentException(String.format("Unable to build zone rules for VTIMEZONE [%s]: %s",
                    timezone.getID(), e.getMessage()), e);
        }
        synchronized (zoneIds) {
            // re-registering a TZID replaces its rules under the zone id it already has..
            var globalId = findGlobalId(timezone.getID());
            if (globalId == null) {
                globalId = allocateGlobalId(timezone.getID());
                if (globalId == null) {
                    return;
                }
            }
            // rules first, so that a concurrent getZoneId never returns an id without rules..
            zoneRules.put(globalId, newZoneRules);
            zoneIds.put(globalId, timezone.getID());
        }
    }

    private @Nullable String findGlobalId(String tzId) {
        return zoneIds.entrySet().stream().filter(entry -> entry.getValue().equals(tzId))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    /**
     * Takes a zone id for a new TZID from the pool shared by every registry in the JVM, unless this registry has
     * reached its limit or the pool is empty. In either case the definition is retained without zone rules, like
     * a definition without observances, so one calendar cannot use up the zone ids of every other registry..
     */
    private @Nullable String allocateGlobalId(String tzId) {
        if (zoneIds.size() >= maxZoneIds) {
            LoggerFactory.getLogger(TimeZoneRegistryImpl.class).warn(
                    "Registry limit of {} zone ids ({}) reached; VTIMEZONE [{}] retained without zone rules",
                    maxZoneIds, KEY_MAX_ZONE_IDS, tzId);
            return null;
        }
        try {
            return ZoneRulesProviderImpl.getInstance().orElseThrow().getZoneIdPool().allocate(this);
        } catch (RuntimeException e) {
            // ZoneIdPool.allocate throws when the shared pool is empty..
            LoggerFactory.getLogger(TimeZoneRegistryImpl.class).warn(
                    "No zone ids available ({}); VTIMEZONE [{}] retained without zone rules", e.getMessage(), tzId);
            return null;
        }
    }

    /**
     * {@inheritDoc}
     * <p>
     * The zone rules built from the cleared definitions go too, and their zone ids return to the pool shared
     * by every registry in the JVM. A TZID that resolved to a definition registered here resolves through
     * {@link TimeZoneRegistry#getGlobalZoneId(String)} again, as it would in a registry that never held one.
     */
    @Override
    public final void clear() {
        timezones.clear();
        synchronized (zoneIds) {
            var pool = ZoneRulesProviderImpl.getInstance().map(ZoneRulesProviderImpl::getZoneIdPool);
            for (String globalId : new ArrayList<>(zoneIds.keySet())) {
                // zone id first, so that a concurrent getZoneId never returns an id without rules..
                zoneIds.remove(globalId);
                zoneRules.remove(globalId);
                pool.ifPresent(p -> p.release(globalId));
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final @Nullable TimeZone getTimeZone(final String id) {
        var timezone = timezones.get(id);
        if (timezone == null) {
            /* A blank TZID is only invalid if it is not declared under the
             * TZID property in the BEGIN:TIMEZONE section. */
            Validate.notBlank(id, "Invalid TimeZone ID: [%s]", id);
            timezone = DEFAULT_TIMEZONES.get(id);
            if (timezone == null) {
                // if timezone not found with identifier, try loading an alias..
                final var alias = ALIASES.getProperty(id);
                if (alias != null) {
                    return getTimeZone(alias);
                } else {
                    synchronized (DEFAULT_TIMEZONES) {
                        // check again as it may be loaded now..
                        timezone = DEFAULT_TIMEZONES.get(id);
                        if (timezone == null) {
                            try {
                                final var vTimeZone = timeZoneLoader.loadVTimeZone(id);
                                if (vTimeZone != null) {
                                    timezone = new TimeZone(vTimeZone);
                                    DEFAULT_TIMEZONES.put(timezone.getID(), timezone);
                                    if (!timezone.getID().equals(id)) {
                                        DEFAULT_TIMEZONES.put(id, timezone);
                                    }
                                } else if (lenientTzResolution) {
                                    // strip global part of id and match on default tz..
                                    var matcher = TZ_ID_SUFFIX.matcher(id);
                                    if (matcher.find()) {
                                        return getTimeZone(matcher.group());
                                    }
                                }
                            } catch (IOException | ParserException e) {
                                var log = LoggerFactory.getLogger(TimeZoneRegistryImpl.class);
                                log.warn("Error occurred loading VTimeZone", e);
                            }
                        }
                    }
                }
            }
        }
        return timezone;
    }

    @Override
    public Map<String, ZoneRules> getZoneRules() {
        return zoneRules;
    }

    @Override
    public ZoneId getZoneId(String tzId) {
        if (!zoneRulesProviderAvailable) {
            return TimeZoneRegistry.getGlobalZoneId(tzId);
        }
        return ZoneId.of(zoneIds.entrySet().stream().filter(entry -> entry.getValue().equals(tzId))
                .findFirst().orElseThrow(() -> new DateTimeException(String.format("Unknown timezone identifier [%s]", tzId))).getKey(),
                TimeZoneRegistry.ZONE_ALIASES);
    }

    @Override
    public @Nullable String getTzId(String zoneId) {
        return zoneIds.get(zoneId);
    }
}
