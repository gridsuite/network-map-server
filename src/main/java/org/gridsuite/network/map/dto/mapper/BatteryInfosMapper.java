/**
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.network.map.dto.mapper;

import com.powsybl.iidm.network.*;
import com.powsybl.iidm.network.extensions.BatteryShortCircuit;
import com.powsybl.iidm.network.extensions.Measurement.Type;
import com.powsybl.iidm.network.extensions.VoltageRegulation;
import com.powsybl.network.store.iidm.impl.MinMaxReactiveLimitsImpl;
import org.gridsuite.network.map.dto.ElementInfos;
import org.gridsuite.network.map.dto.InfoTypeParameters;
import org.gridsuite.network.map.dto.common.MinMaxReactiveLimitsMapData;
import org.gridsuite.network.map.dto.common.ReactiveCapabilityCurveMapData;
import org.gridsuite.network.map.dto.definition.battery.BatteryFormInfos;
import org.gridsuite.network.map.dto.definition.battery.BatteryTabInfos;
import org.gridsuite.network.map.dto.utils.ElementUtils;
import org.gridsuite.network.map.dto.utils.ExtensionUtils;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.gridsuite.network.map.dto.InfoTypeParameters.QUERY_PARAM_LOAD_BUS;
import static org.gridsuite.network.map.dto.InfoTypeParameters.QUERY_PARAM_LOAD_REGULATING_TERMINALS;
import static org.gridsuite.network.map.dto.utils.ElementUtils.*;

/**
 * @author AJELLAL Ali <ali.ajellal at rte-france.com>
 */
public final class BatteryInfosMapper {

    private BatteryInfosMapper() {
    }

    public static ElementInfos toData(Identifiable<?> identifiable, InfoTypeParameters infoTypeParameters) {
        boolean loadBus = Boolean.parseBoolean(infoTypeParameters.getOptionalParameters().get(QUERY_PARAM_LOAD_BUS));
        return switch (infoTypeParameters.getInfoType()) {
            case TAB -> toTabInfos(identifiable, isLoadRegulatingTerminals(infoTypeParameters), loadBus);
            case FORM -> toFormInfos(identifiable);
            case LIST -> ElementInfosMapper.toInfosWithType(identifiable);
            default -> throw handleUnsupportedInfoType(infoTypeParameters.getInfoType(), "Battery");
        };
    }

    private static boolean isLoadRegulatingTerminals(InfoTypeParameters infoTypeParameters) {
        return Optional.ofNullable(infoTypeParameters.getOptionalParameters().get(QUERY_PARAM_LOAD_REGULATING_TERMINALS))
                .map(Boolean::valueOf).orElse(false);
    }

    private static List<ReactiveCapabilityCurveMapData> getReactiveCapabilityCurvePoints(Collection<ReactiveCapabilityCurve.Point> points) {
        return points.stream()
                .map(point -> ReactiveCapabilityCurveMapData.builder()
                        .p(point.getP())
                        .maxQ(point.getMaxQ())
                        .minQ(point.getMinQ())
                        .build())
                .collect(Collectors.toList());
    }

    private static BatteryFormInfos toFormInfos(Identifiable<?> identifiable) {
        Battery battery = (Battery) identifiable;
        Terminal terminal = battery.getTerminal();
        BatteryFormInfos.BatteryFormInfosBuilder<?, ?> builder = BatteryFormInfos.builder()
                .name(battery.getOptionalName().orElse(null))
                .id(battery.getId())
                .voltageLevelId(terminal.getVoltageLevel().getId())
                .busOrBusbarSectionId(getBusOrBusbarSection(terminal))
                .targetP(battery.getTargetP())
                .targetQ(nullIfNan(battery.getTargetQ()))
                .minP(battery.getMinP())
                .maxP(battery.getMaxP())
                .p(nullIfNan(terminal.getP()))
                .terminalConnected(terminal.isConnected())
                .q(nullIfNan(terminal.getQ()))
                .properties(getProperties(battery))
                .connectablePosition(ExtensionUtils.toMapConnectablePosition(battery, 0))
                .batteryShortCircuit(ExtensionUtils.toShortCircuit(() -> battery.getExtension(BatteryShortCircuit.class)));

        ReactiveLimits reactiveLimits = battery.getReactiveLimits();
        if (reactiveLimits != null) {
            ReactiveLimitsKind limitsKind = reactiveLimits.getKind();
            if (limitsKind == ReactiveLimitsKind.MIN_MAX) {
                MinMaxReactiveLimits minMaxReactiveLimits = battery.getReactiveLimits(MinMaxReactiveLimitsImpl.class);
                builder.minMaxReactiveLimits(MinMaxReactiveLimitsMapData.builder().maxQ(minMaxReactiveLimits.getMaxQ()).minQ(minMaxReactiveLimits.getMinQ()).build());
            } else if (limitsKind == ReactiveLimitsKind.CURVE) {
                ReactiveCapabilityCurve capabilityCurve = battery.getReactiveLimits(ReactiveCapabilityCurve.class);
                builder.reactiveCapabilityCurvePoints(getReactiveCapabilityCurvePoints(capabilityCurve.getPoints()));
            }
        }

        builder.activePowerControl(ExtensionUtils.toActivePowerControl(battery));

        builder.measurementP(ExtensionUtils.toMeasurement(battery, Type.ACTIVE_POWER, 0))
                .measurementQ(ExtensionUtils.toMeasurement(battery, Type.REACTIVE_POWER, 0));

        VoltageRegulation voltageRegulation = battery.getExtension(VoltageRegulation.class);
        if (voltageRegulation != null) {
            if (voltageRegulation.getRegulatingTerminal() != null && !voltageRegulation.getRegulatingTerminal().equals(battery.getTerminal())) {
                builder.regulatingTerminalVlName(voltageRegulation.getRegulatingTerminal().getVoltageLevel().getOptionalName().orElse(null))
                        .regulatingTerminalConnectableId(voltageRegulation.getRegulatingTerminal().getConnectable().getId())
                        .regulatingTerminalConnectableType(voltageRegulation.getRegulatingTerminal().getConnectable().getType().name())
                        .regulatingTerminalVlId(voltageRegulation.getRegulatingTerminal().getVoltageLevel().getId());
            }
            builder.voltageRegulatorOn(voltageRegulation.isVoltageRegulatorOn())
                    .targetV(nullIfNan(voltageRegulation.getTargetV()));
        }

        return builder.build();
    }

    private static BatteryTabInfos toTabInfos(Identifiable<?> identifiable, boolean loadRegulatingTerminals, boolean loadBus) {
        Battery battery = (Battery) identifiable;
        Terminal terminal = battery.getTerminal();
        BatteryTabInfos.BatteryTabInfosBuilder<?, ?> builder = BatteryTabInfos.builder()
            .name(battery.getOptionalName().orElse(null))
            .id(battery.getId())
            .terminalConnected(terminal.isConnected())
            .voltageLevelId(terminal.getVoltageLevel().getId())
            .nominalVoltage(terminal.getVoltageLevel().getNominalV())
            .country(mapCountry(terminal.getVoltageLevel().getSubstation().orElse(null)))
            .targetP(battery.getTargetP())
            .targetQ(nullIfNan(battery.getTargetQ()))
            .minP(battery.getMinP())
            .maxP(battery.getMaxP())
            .p(nullIfNan(terminal.getP()))
            .properties(getProperties(battery))
            .q(nullIfNan(terminal.getQ()));

        if (loadBus) {
            builder.bus(toBusInfos(terminal.getBusView().getBus()));
        }

        VoltageRegulation voltageRegulation = battery.getExtension(VoltageRegulation.class);
        builder.targetV(voltageRegulation != null ? voltageRegulation.getTargetV() : null);
        builder.voltageRegulatorOn(voltageRegulation != null && voltageRegulation.isVoltageRegulatorOn());

        if (loadRegulatingTerminals && voltageRegulation != null) {
            Terminal regulatingTerminal = voltageRegulation.getRegulatingTerminal();
            builder.regulationType(RegulationType.LOCAL.name());
            //If there is no regulating terminal in file, regulating terminal voltage level is equal to battery voltage level
            if (regulatingTerminal != null && !regulatingTerminal.equals(terminal)) {
                builder.regulatingTerminalVlName(regulatingTerminal.getVoltageLevel().getOptionalName().orElse(null));
                builder.regulatingTerminalConnectableId(regulatingTerminal.getConnectable().getId());
                builder.regulatingTerminalConnectableType(regulatingTerminal.getConnectable().getType().name());
                builder.regulatingTerminalVlId(regulatingTerminal.getVoltageLevel().getId());
                builder.regulationType(RegulationType.REMOTE.name());
            }
        }

        builder.connectablePosition(ExtensionUtils.toMapConnectablePosition(battery, 0))
               .activePowerControl(ExtensionUtils.toActivePowerControl(battery))
               .batteryShortCircuit(ExtensionUtils.toShortCircuit(() -> battery.getExtension(BatteryShortCircuit.class)));

        // voltageLevel and substation properties
        builder.voltageLevelProperties(getProperties(terminal.getVoltageLevel()));
        builder.substationProperties(terminal.getVoltageLevel().getSubstation().map(ElementUtils::getProperties).orElse(null));

        ReactiveLimits reactiveLimits = battery.getReactiveLimits();
        if (reactiveLimits != null) {
            ReactiveLimitsKind limitsKind = reactiveLimits.getKind();
            if (limitsKind == ReactiveLimitsKind.MIN_MAX) {
                MinMaxReactiveLimits minMaxReactiveLimits = battery.getReactiveLimits(MinMaxReactiveLimitsImpl.class);
                builder.minMaxReactiveLimits(MinMaxReactiveLimitsMapData.builder().maxQ(minMaxReactiveLimits.getMaxQ()).minQ(minMaxReactiveLimits.getMinQ()).build());
            } else if (limitsKind == ReactiveLimitsKind.CURVE) {
                ReactiveCapabilityCurve capabilityCurve = battery.getReactiveLimits(ReactiveCapabilityCurve.class);
                builder.reactiveCapabilityCurvePoints(getReactiveCapabilityCurvePoints(capabilityCurve.getPoints()));
            }
        }

        builder.measurementP(ExtensionUtils.toMeasurement(battery, Type.ACTIVE_POWER, 0))
            .measurementQ(ExtensionUtils.toMeasurement(battery, Type.REACTIVE_POWER, 0));

        builder.injectionObservability(ExtensionUtils.toInjectionObservability(battery));

        return builder.build();
    }

}
