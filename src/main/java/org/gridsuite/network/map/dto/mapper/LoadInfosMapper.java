/**
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.network.map.dto.mapper;

import com.powsybl.iidm.network.Identifiable;
import com.powsybl.iidm.network.Load;
import com.powsybl.iidm.network.Terminal;
import com.powsybl.iidm.network.extensions.Measurement.Type;
import org.gridsuite.network.map.dto.ElementInfos;
import org.gridsuite.network.map.dto.InfoTypeParameters;
import org.gridsuite.network.map.dto.definition.load.LoadFormInfos;
import org.gridsuite.network.map.dto.definition.load.LoadTabInfos;
import org.gridsuite.network.map.dto.definition.load.LoadTooltipInfos;
import org.gridsuite.network.map.dto.utils.ElementUtils;
import org.gridsuite.network.map.dto.utils.ExtensionUtils;

import static org.gridsuite.network.map.dto.InfoTypeParameters.QUERY_PARAM_LOAD_BUS;
import static org.gridsuite.network.map.dto.utils.ElementUtils.*;

/**
 * @author Slimane Amar <slimane.amar at rte-france.com>
 */
public final class LoadInfosMapper {

    private LoadInfosMapper() {
    }

    public static ElementInfos toData(Identifiable<?> identifiable, InfoTypeParameters infoTypeParameters) {
        boolean loadBus = Boolean.parseBoolean(infoTypeParameters.getOptionalParameters().get(QUERY_PARAM_LOAD_BUS));
        return switch (infoTypeParameters.getInfoType()) {
            case TAB -> toTabInfos(identifiable, loadBus);
            case FORM -> toFormInfos(identifiable);
            case TOOLTIP -> toTooltipInfos(identifiable);
            case LIST -> ElementInfosMapper.toInfosWithType(identifiable);
            default -> throw handleUnsupportedInfoType(infoTypeParameters.getInfoType(), "Load");
        };
    }

    private static LoadFormInfos toFormInfos(Identifiable<?> identifiable) {
        Load load = (Load) identifiable;
        Terminal terminal = load.getTerminal();
        LoadFormInfos.LoadFormInfosBuilder<?, ?> builder = LoadFormInfos.builder()
                .name(load.getOptionalName().orElse(null))
                .id(load.getId())
                .type(load.getLoadType())
                .terminalConnected(terminal.isConnected())
                .voltageLevelId(terminal.getVoltageLevel().getId())
                .p0(load.getP0())
                .q0(load.getQ0())
                .properties(getProperties(load));

        if (!Double.isNaN(terminal.getP())) {
            builder.p(terminal.getP());
        }
        if (!Double.isNaN(terminal.getQ())) {
            builder.q(terminal.getQ());
        }

        builder.busOrBusbarSectionId(getBusOrBusbarSection(terminal));
        builder.connectablePosition(ExtensionUtils.toMapConnectablePosition(load, 0));

        builder.measurementP(ExtensionUtils.toMeasurement(load, Type.ACTIVE_POWER, 0))
            .measurementQ(ExtensionUtils.toMeasurement(load, Type.REACTIVE_POWER, 0));

        return builder.build();
    }

    private static LoadTooltipInfos toTooltipInfos(Identifiable<?> identifiable) {
        Load load = (Load) identifiable;
        LoadTooltipInfos.LoadTooltipInfosBuilder<?, ?> builder = LoadTooltipInfos.builder()
                .name(load.getOptionalName().orElse(null))
                .id(load.getId())
                .properties(getProperties(load))
                .p0(load.getP0())
                .q0(load.getQ0());
        return builder.build();
    }

    private static LoadTabInfos toTabInfos(Identifiable<?> identifiable, boolean loadBus) {
        Load load = (Load) identifiable;
        Terminal terminal = load.getTerminal();
        LoadTabInfos.LoadTabInfosBuilder<?, ?> builder = LoadTabInfos.builder()
                .name(load.getOptionalName().orElse(null))
                .id(load.getId())
                .type(load.getLoadType())
                .terminalConnected(terminal.isConnected())
                .voltageLevelId(terminal.getVoltageLevel().getId())
                .nominalVoltage(terminal.getVoltageLevel().getNominalV())
                .country(mapCountry(terminal.getVoltageLevel().getSubstation().orElse(null)))
                .p0(load.getP0())
                .properties(getProperties(load))
                .q0(load.getQ0())
                .bus(loadBus ? toBusInfos(terminal.getBusView().getBus()) : null);

        if (!Double.isNaN(terminal.getP())) {
            builder.p(terminal.getP());
        }
        if (!Double.isNaN(terminal.getQ())) {
            builder.q(terminal.getQ());
        }

        builder.connectablePosition(ExtensionUtils.toMapConnectablePosition(load, 0));

        // voltageLevel and substation properties
        builder.voltageLevelProperties(getProperties(terminal.getVoltageLevel()));
        builder.substationProperties(terminal.getVoltageLevel().getSubstation().map(ElementUtils::getProperties).orElse(null));

        builder.measurementP(ExtensionUtils.toMeasurement(load, Type.ACTIVE_POWER, 0))
            .measurementQ(ExtensionUtils.toMeasurement(load, Type.REACTIVE_POWER, 0));

        builder.injectionObservability(ExtensionUtils.toInjectionObservability(load));

        return builder.build();
    }
}
