/**
 * Copyright (c) 2026, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 * SPDX-License-Identifier: MPL-2.0
 */
package org.gridsuite.network.map.dto.mapper;

import com.powsybl.iidm.network.Battery;
import com.powsybl.iidm.network.Bus;
import com.powsybl.iidm.network.BusbarSection;
import com.powsybl.iidm.network.Load;
import com.powsybl.iidm.network.Network;
import com.powsybl.iidm.network.ShuntCompensator;
import com.powsybl.iidm.network.StaticVarCompensator;
import com.powsybl.iidm.network.Substation;
import com.powsybl.iidm.network.TopologyKind;
import com.powsybl.iidm.network.TwoWindingsTransformer;
import com.powsybl.iidm.network.VoltageLevel;
import org.gridsuite.network.map.dto.ElementInfos;
import org.gridsuite.network.map.dto.InfoTypeParameters;
import org.gridsuite.network.map.dto.definition.battery.BatteryTabInfos;
import org.gridsuite.network.map.dto.definition.branch.BranchTabInfos;
import org.gridsuite.network.map.dto.definition.branch.twowindingstransformer.TwoWindingsTransformerTabInfos;
import org.gridsuite.network.map.dto.definition.busbarsection.BusBarSectionTabInfos;
import org.gridsuite.network.map.dto.definition.load.LoadTabInfos;
import org.gridsuite.network.map.dto.definition.shuntcompensator.ShuntCompensatorTabInfos;
import org.gridsuite.network.map.dto.definition.staticvarcompensator.StaticVarCompensatorTabInfos;
import org.gridsuite.network.map.dto.definition.topology.BusInfos;
import org.gridsuite.network.map.dto.utils.ElementUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static org.gridsuite.network.map.dto.InfoTypeParameters.QUERY_PARAM_LOAD_BUS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class BusInfosMapperTest {

    @ParameterizedTest
    @CsvSource({
        "225.5, -12.25, 225.5, -12.25",
        "NaN, -12.25, , -12.25",
        "225.5, NaN, 225.5, ",
        "NaN, NaN, , "
    })
    void toBusInfosMapsVoltageAndAngle(double v, double angle, Double expectedV, Double expectedAngle) {
        Network network = Network.create("test", "test");
        Bus bus = network.newVoltageLevel()
                .setId("VL")
                .setNominalV(225)
                .setTopologyKind(TopologyKind.BUS_BREAKER)
                .add()
                .getBusBreakerView().newBus().setId("BUS").add();
        bus.setV(v);
        bus.setAngle(angle);

        BusInfos infos = ElementUtils.toBusInfos(bus);

        assertNotNull(infos);
        assertEquals("BUS", infos.getId());
        assertEquals(expectedV, infos.getV());
        assertEquals(expectedAngle, infos.getAngle());
    }

    @Test
    void toBusInfosReturnsNullForNullBus() {
        assertNull(ElementUtils.toBusInfos(null));
    }

    @Test
    void tabMappersLoadBusOnlyWhenEnabled() {
        Network network = Network.create("test", "test");
        Substation substation = network.newSubstation().setId("S1").add();
        VoltageLevel vl1 = substation.newVoltageLevel()
                .setId("VL1")
                .setNominalV(225)
                .setTopologyKind(TopologyKind.BUS_BREAKER)
                .add();
        Bus bus1 = vl1.getBusBreakerView().newBus().setId("B1").add();
        bus1.setV(225.0).setAngle(1.5);

        VoltageLevel vl2 = substation.newVoltageLevel()
                .setId("VL2")
                .setNominalV(400)
                .setTopologyKind(TopologyKind.BUS_BREAKER)
                .add();
        Bus bus2 = vl2.getBusBreakerView().newBus().setId("B2").add();
        bus2.setV(400.0).setAngle(-2.5);

        TwoWindingsTransformer twt = substation.newTwoWindingsTransformer()
                .setId("TWT1")
                .setVoltageLevel1("VL1").setBus1("B1").setConnectableBus1("B1")
                .setVoltageLevel2("VL2").setBus2("B2").setConnectableBus2("B2")
                .setR(0.5).setX(2.0).setG(0.0).setB(0.0)
                .setRatedU1(225.0).setRatedU2(400.0)
                .add();
        Load load = vl1.newLoad().setId("L1").setBus("B1").setConnectableBus("B1").setP0(10).setQ0(5).add();
        Battery battery = vl1.newBattery().setId("BAT1").setBus("B1").setConnectableBus("B1")
                .setTargetP(10).setTargetQ(5).setMinP(-50).setMaxP(50).add();
        StaticVarCompensator svc = vl1.newStaticVarCompensator().setId("SVC1").setBus("B1").setConnectableBus("B1")
                .setBmin(-0.1).setBmax(0.1).setRegulationMode(StaticVarCompensator.RegulationMode.VOLTAGE)
                .setVoltageSetpoint(225.0).setRegulating(false).add();
        ShuntCompensator shunt = vl1.newShuntCompensator().setId("SHUNT1")
                .newLinearModel().setMaximumSectionCount(2).setBPerSection(0.01).add()
                .setSectionCount(1).setBus("B1").setConnectableBus("B1").add();

        VoltageLevel vlNb = substation.newVoltageLevel()
                .setId("VLNB")
                .setNominalV(225)
                .setTopologyKind(TopologyKind.NODE_BREAKER)
                .add();
        BusbarSection bbs = vlNb.getNodeBreakerView().newBusbarSection().setId("BBS1").setNode(0).add();
        vlNb.newLoad().setId("LNB").setNode(1).setP0(1).setQ0(0).add();
        vlNb.getNodeBreakerView().newInternalConnection().setNode1(0).setNode2(1).add();

        InfoTypeParameters withBus = new InfoTypeParameters(ElementInfos.InfoType.TAB, Map.of(QUERY_PARAM_LOAD_BUS, "true"));
        InfoTypeParameters withoutBus = new InfoTypeParameters(ElementInfos.InfoType.TAB, Map.of(QUERY_PARAM_LOAD_BUS, "false"));

        BranchTabInfos branchWithBus = (BranchTabInfos) BranchInfosMapper.toData(twt, withBus);
        assertEquals("VL1_0", branchWithBus.getBus1().getId());
        assertEquals(225.0, branchWithBus.getBus1().getV());
        assertEquals("VL2_0", branchWithBus.getBus2().getId());
        assertEquals(-2.5, branchWithBus.getBus2().getAngle());
        BranchTabInfos branchWithoutBus = (BranchTabInfos) BranchInfosMapper.toData(twt, withoutBus);
        assertNull(branchWithoutBus.getBus1());
        assertNull(branchWithoutBus.getBus2());

        TwoWindingsTransformerTabInfos twtWithBus = (TwoWindingsTransformerTabInfos) TwoWindingsTransformerInfosMapper.toData(twt, withBus);
        assertEquals("VL1_0", twtWithBus.getBus1().getId());
        assertEquals("VL2_0", twtWithBus.getBus2().getId());
        TwoWindingsTransformerTabInfos twtWithoutBus = (TwoWindingsTransformerTabInfos) TwoWindingsTransformerInfosMapper.toData(twt, withoutBus);
        assertNull(twtWithoutBus.getBus1());
        assertNull(twtWithoutBus.getBus2());

        LoadTabInfos loadWithBus = (LoadTabInfos) LoadInfosMapper.toData(load, withBus);
        assertEquals("VL1_0", loadWithBus.getBus().getId());
        assertEquals(225.0, loadWithBus.getBus().getV());
        assertNull(((LoadTabInfos) LoadInfosMapper.toData(load, withoutBus)).getBus());

        BatteryTabInfos batteryWithBus = (BatteryTabInfos) BatteryInfosMapper.toData(battery, withBus);
        assertEquals("VL1_0", batteryWithBus.getBus().getId());
        assertEquals(1.5, batteryWithBus.getBus().getAngle());
        assertNull(((BatteryTabInfos) BatteryInfosMapper.toData(battery, withoutBus)).getBus());

        StaticVarCompensatorTabInfos svcWithBus = (StaticVarCompensatorTabInfos) StaticVarCompensatorInfosMapper.toData(svc, withBus);
        assertEquals("VL1_0", svcWithBus.getBus().getId());
        assertNull(((StaticVarCompensatorTabInfos) StaticVarCompensatorInfosMapper.toData(svc, withoutBus)).getBus());

        ShuntCompensatorTabInfos shuntWithBus = (ShuntCompensatorTabInfos) ShuntCompensatorMapper.toData(shunt, withBus);
        assertEquals("VL1_0", shuntWithBus.getBus().getId());
        assertEquals(225.0, shuntWithBus.getBus().getV());
        assertEquals(1.5, shuntWithBus.getBus().getAngle());
        assertNull(((ShuntCompensatorTabInfos) ShuntCompensatorMapper.toData(shunt, withoutBus)).getBus());
        assertNull(((ShuntCompensatorTabInfos) ShuntCompensatorMapper.toData(shunt, InfoTypeParameters.TAB)).getBus());
        shunt.getTerminal().disconnect();
        assertNull(((ShuntCompensatorTabInfos) ShuntCompensatorMapper.toData(shunt, withBus)).getBus());

        BusBarSectionTabInfos bbsWithBus = (BusBarSectionTabInfos) BusBarSectionInfosMapper.toData(bbs, withBus);
        assertEquals("VLNB_0", bbsWithBus.getBus().getId());
        assertNull(((BusBarSectionTabInfos) BusBarSectionInfosMapper.toData(bbs, withoutBus)).getBus());
    }
}
