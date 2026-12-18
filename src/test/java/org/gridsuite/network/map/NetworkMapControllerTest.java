/**
 * Copyright (c) 2021, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package org.gridsuite.network.map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.io.ByteStreams;
import com.powsybl.commons.PowsyblException;
import com.powsybl.iidm.network.*;
import com.powsybl.iidm.network.extensions.*;
import com.powsybl.iidm.network.test.EurostagTutorialExample1Factory;
import com.powsybl.iidm.network.test.NetworkTest1Factory;
import com.powsybl.network.store.client.NetworkStoreService;
import com.powsybl.network.store.client.PreloadingStrategy;
import com.powsybl.network.store.iidm.impl.NetworkFactoryImpl;
import com.rte_france.powsybl.iidm.network.extensions.api.VoltageLevelInvalidity;
import org.gridsuite.network.map.dto.ElementInfos.InfoType;
import org.gridsuite.network.map.dto.ElementType;
import org.gridsuite.network.map.dto.utils.ExtensionUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.LinkedMultiValueMap;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.gridsuite.network.map.dto.InfoTypeParameters.QUERY_PARAM_BUS_ID_TO_ICC_VALUES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Geoffroy Jamgotchian <geoffroy.jamgotchian at rte-france.com>
 * @author Franck Lecuyer <franck.lecuyer at rte-france.com>
 */
@AutoConfigureMockMvc
@SpringBootTest
public class NetworkMapControllerTest {

    private static final UUID NETWORK_UUID = UUID.fromString("7928181c-7977-4592-ba19-88027e4254e4");
    private static final UUID NETWORK_2_UUID = UUID.fromString("9828181c-7977-4592-ba19-8976e4254e");

    private static final UUID NOT_FOUND_NETWORK_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

    private static final String VARIANT_ID = "variant_1";
    private static final String VARIANT_ID_2 = "variant_2";
    private static final String VARIANT_ID_NOT_FOUND = "variant_notFound";

    public static final String QUERY_PARAM_SUBSTATION_ID = "substationId";

    public static final String QUERY_PARAM_VARIANT_ID = "variantId";
    public static final String QUERY_PARAM_ELEMENT_TYPE = "elementType";
    public static final String QUERY_PARAM_INFO_TYPE = "infoType";
    public static final String QUERY_PARAM_SIDE = "side";
    public static final String QUERY_PARAM_ADDITIONAL_PARAMS = "optionalParameters";
    public static final String QUERY_FORMAT_ADDITIONAL_PARAMS = QUERY_PARAM_ADDITIONAL_PARAMS + "[%s]";
    public static final String QUERY_PARAM_DC_POWER_FACTOR = "dcPowerFactor";
    public static final String QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS = "loadOperationalLimitGroups";
    public static final String QUERY_PARAM_LOAD_REGULATING_TERMINALS = "loadRegulatingTerminals";
    public static final String QUERY_PARAM_LOAD_BUS = "loadBus";
    public static final String QUERY_PARAM_LOAD_NETWORK_COMPONENTS = "loadNetworkComponents";
    public static final String QUERY_PARAM_NOMINAL_VOLTAGES = "nominalVoltages";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private NetworkStoreService networkStoreService;

    @Autowired
    private ObjectMapper objectMapper;

    private Network network;

    private MockedStatic<ExtensionUtils> extensionUtilsMock;

    @SuppressWarnings("checkstyle:MethodLength")
    @BeforeEach
    void setUp() {
        extensionUtilsMock = Mockito.mockStatic(ExtensionUtils.class, Mockito.CALLS_REAL_METHODS);
        network = EurostagTutorialExample1Factory.createWithMoreGenerators(new NetworkFactoryImpl());
        Line l1 = network.getLine("NHV1_NHV2_1");
        l1.getTerminal1().setP(1.1)
                .setQ(2.2);
        l1.getTerminal2().setP(3.33)
                .setQ(4.44);
        l1.setB1(5).setB2(6).setG1(7).setG2(8);
        l1.setR(9).setX(10);
        l1.newOperationalLimitsGroup1("limit set 1");
        l1.newOperationalLimitsGroup2("limit set 1");
        l1.setSelectedOperationalLimitsGroup1("limit set 1");
        l1.setSelectedOperationalLimitsGroup2("limit set 1");
        l1.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        l1.newCurrentLimits1().setPermanentLimit(700.4)
                .beginTemporaryLimit()
                .setName("IT5")
                .setValue(250.0)
                .setAcceptableDuration(300)
                .endTemporaryLimit()
                .add();
        l1.newCurrentLimits2().setPermanentLimit(800.8)
                .beginTemporaryLimit()
                .setName("IT10")
                .setValue(200.0)
                .setAcceptableDuration(600)
                .endTemporaryLimit()
                .beginTemporaryLimit()
                .setName("IT20")
                .setValue(300.0)
                .setAcceptableDuration(1200)
                .endTemporaryLimit()
                .add();
        l1.newExtension(ConnectablePositionAdder.class)
                .newFeeder1()
                .withName("feederName1")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .newFeeder2()
                .withName("feederName2")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.BOTTOM).add()
                .add();

        // add limits properties on operational limits group side 1
        Optional<OperationalLimitsGroup> op = l1.getOperationalLimitsGroup1("limit set 1");
        if (op.isPresent()) {
            op.get().setProperty("prop1", "value1");
            op.get().setProperty("prop2", "value2");
        }

        Line l2 = network.getLine("NHV1_NHV2_2");
        l2.newOperationalLimitsGroup1("group1").newCurrentLimits()
            .setPermanentLimit(220.0)
            .beginTemporaryLimit()
            .setName("temporary1")
            .setAcceptableDuration(100)
            .setValue(50.)
            .setFictitious(false)
            .endTemporaryLimit()
            .beginTemporaryLimit()
            .setName("temporary2")
            .setAcceptableDuration(150)
            .setValue(70.)
            .setFictitious(false)
            .endTemporaryLimit()
            .add();
        l2.newOperationalLimitsGroup1("group2").newCurrentLimits()
            .setPermanentLimit(250.0)
            .beginTemporaryLimit()
            .setName("temporary1")
            .setAcceptableDuration(200)
            .setValue(90.)
            .setFictitious(false)
            .endTemporaryLimit()
            .add();
        l2.setSelectedOperationalLimitsGroup1("group1");

        l2.newOperationalLimitsGroup2("group3").newCurrentLimits()
            .setPermanentLimit(300.)
            .beginTemporaryLimit()
            .setName("temporary1")
            .setAcceptableDuration(150)
            .setValue(110.)
            .setFictitious(false)
            .endTemporaryLimit()
            .add();
        l2.newOperationalLimitsGroup2("group4").newCurrentLimits()
            .setPermanentLimit(320.)
            .beginTemporaryLimit()
            .setName("temporary1")
            .setAcceptableDuration(200)
            .setValue(130.)
            .setFictitious(false)
            .endTemporaryLimit()
            .add();
        l2.setSelectedOperationalLimitsGroup2("group4");

        network.getSubstation("P2").setCountry(null);

        TwoWindingsTransformer t1 = network.getTwoWindingsTransformer("NHV2_NLOAD");
        t1.getTerminal1().setP(5.5)
                .setQ(6.6);
        t1.getTerminal2().setP(7.77)
                .setQ(8.88);
        t1.getRatioTapChanger().setTapPosition(2);
        t1.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        t1.getTerminal1().disconnect();
        t1.newExtension(ConnectablePositionAdder.class)
                .newFeeder1()
                .withName("feederName1")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .newFeeder2()
                .withName("feederName2")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.BOTTOM).add()
                .add();

        TwoWindingsTransformer t2 = network.getTwoWindingsTransformer("NGEN_NHV1");
        t2.getTerminal1().disconnect();
        t2.getTerminal2().disconnect();
        t2.getTerminal1().setP(11.1)
                .setQ(12.2);
        t2.getTerminal2().setP(13.33)
                .setQ(14.44);
        t2.newOperationalLimitsGroup1("limit set 1");
        t2.newOperationalLimitsGroup2("limit set 1");
        t2.setSelectedOperationalLimitsGroup1("limit set 1");
        t2.setSelectedOperationalLimitsGroup2("limit set 1");
        t2.newCurrentLimits1().setPermanentLimit(750.4)
                .beginTemporaryLimit()
                .setName("IT5")
                .setValue(300)
                .setAcceptableDuration(2087)
                .endTemporaryLimit()
                .add();
        t2.newCurrentLimits2().setPermanentLimit(780.6)
                .beginTemporaryLimit()
                .setName("N/A")
                .setValue(2147483647)
                .setAcceptableDuration(664)
                .endTemporaryLimit()
                .beginTemporaryLimit()
                .setName("IT20")
                .setValue(1200)
                .setAcceptableDuration(961)
                .endTemporaryLimit()
                .add();
        t2.newPhaseTapChanger()
                .beginStep()
                .setAlpha(1)
                .setRho(0.85f)
                .setR(0.0)
                .setX(0.0)
                .setG(0.0)
                .setB(0.0)
                .endStep()
                .beginStep()
                .setAlpha(1)
                .setRho(0.90f)
                .setR(0.0)
                .setX(0.0)
                .setG(0.0)
                .setB(0.0)
                .endStep()
                .setTapPosition(1)
                .setRegulating(true)
                .setRegulationMode(PhaseTapChanger.RegulationMode.CURRENT_LIMITER)
                .setRegulationValue(10)
                .setRegulationTerminal(t2.getTerminal1())
                .setTargetDeadband(0)
                .add();
        t2.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        t2.newExtension(ConnectablePositionAdder.class)
                .newFeeder1()
                .withName("feederName1")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .newFeeder2()
                .withName("feederName2")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.BOTTOM).add()
                .add();
        t2.newExtension(DiscreteMeasurementsAdder.class).add();
        DiscreteMeasurements<TwoWindingsTransformer> t2DiscreteMeasurements = t2.getExtension(DiscreteMeasurements.class);
        t2DiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.RATIO_TAP_CHANGER).setValid(true).setValue(11)
                .add();
        t2DiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.PHASE_TAP_CHANGER).setValid(false).setValue(7)
                .add();

        //add substation p0 that is not attached to voltage levels
        Substation p0 = network.newSubstation().setId("P0").add();
        p0 .setCountry(Country.FR);

        Substation p1 = network.getSubstation("P1");
        p1.setProperty("Country", "FR");
        p1.setName("P1_Name");

        VoltageLevel vlgen = network.getVoltageLevel("VLGEN");
        vlgen.setName("VLGEN_Name");
        vlgen.setProperty("Country", "FR");
        vlgen.setHighVoltageLimit(400.0);
        vlgen.setLowVoltageLimit(200.0);
        vlgen.newExtension(IdentifiableShortCircuitAdder.class).withIpMin(10).withIpMax(120).add();

        TwoWindingsTransformerAdder twoWindingsTransformerAdder = p1.newTwoWindingsTransformer();
        twoWindingsTransformerAdder.setId("NGEN_NHV2")
                .setVoltageLevel1("VLGEN")
                .setBus1("NGEN")
                .setConnectableBus1("NGEN")
                .setRatedU1(400.)
                .setVoltageLevel2("VLHV1")
                .setBus2("NHV1")
                .setConnectableBus2("NHV1")
                .setRatedU2(158.)
                .setR(47)
                .setG(27)
                .setB(17)
                .setX(23)
                .add();

        TwoWindingsTransformer t3 = network.getTwoWindingsTransformer("NGEN_NHV2");
        t3.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        t3.newCurrentLimits1().setPermanentLimit(300.4)
                .beginTemporaryLimit()
                .setName("IT20")
                .setValue(400)
                .setAcceptableDuration(87)
                .endTemporaryLimit()
                .add();
        t3.newCurrentLimits2().setPermanentLimit(280.6)
                .beginTemporaryLimit()
                .setName("N/A")
                .setValue(98)
                .setAcceptableDuration(34)
                .endTemporaryLimit()
                .add();
        t3.newExtension(MeasurementsAdder.class).add();
        Measurements<TwoWindingsTransformer> t3Measurements = t3.getExtension(Measurements.class);
        t3Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setSide(ThreeSides.ONE).setValid(true).setValue(27).add();
        t3Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setSide(ThreeSides.ONE).setValid(true).setValue(13).add();
        t3Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setSide(ThreeSides.TWO).setValid(false).setValue(68).add();
        t3Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setSide(ThreeSides.TWO).setValid(false).setValue(53).add();
        t3.newExtension(DiscreteMeasurementsAdder.class).add();
        DiscreteMeasurements<TwoWindingsTransformer> t3DiscreteMeasurements = t3.getExtension(DiscreteMeasurements.class);
        t3DiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.RATIO_TAP_CHANGER).setValid(true).setValue(11)
                .add();
        t3DiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.PHASE_TAP_CHANGER).setValid(false).setValue(7)
                .add();
        t3.newExtension(BranchObservabilityAdder.class)
                .withStandardDeviationP1(23.31)
                .withRedundantP1(true)
                .withStandardDeviationQ1(23.25)
                .withRedundantQ1(true)
                .withStandardDeviationP2(23.31)
                .withRedundantP2(true)
                .withStandardDeviationQ2(23.25)
                .withRedundantQ2(true)
                .withObservable(true)
                .add();
        t3.newExtension(TwoWindingsTransformerToBeEstimatedAdder.class)
                .withPhaseTapChangerStatus(true)
                .withRatioTapChangerStatus(false)
                .add();

        Generator gen = network.getGenerator("GEN");
        gen.getTerminal().setP(25);
        gen.getTerminal().setQ(32);
        gen.setTargetP(28);
        gen.setRatedS(27);
        gen.newExtension(ActivePowerControlAdder.class).withParticipate(true).withDroop(4).withMaxTargetP(8000).add();
        gen.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();
        gen.setRegulatingTerminal(network.getLine("NHV1_NHV2_1").getTerminal("VLHV1"));
        gen.newMinMaxReactiveLimits().setMinQ(-500)
                .setMaxQ(500)
                .add();
        gen.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();
        gen.newExtension(CoordinatedReactiveControlAdder.class)
                .withQPercent(10.0)
                .add();
        gen.newExtension(GeneratorStartupAdder.class)
                .withPlannedActivePowerSetpoint(0.3)
                .withMarginalCost(3)
                .withPlannedOutageRate(0.4)
                .withForcedOutageRate(0.5)
                .add();
        gen.newExtension(MeasurementsAdder.class).add();
        Measurements<Generator> genMeasurements = gen.getExtension(Measurements.class);
        genMeasurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(true).setValue(50).putProperty("validity", "0").add();
        genMeasurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(true).setValue(5).add();

        gen.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(19.65)
                .withRedundantP(true)
                .withStandardDeviationQ(12.76)
                .withRedundantQ(true)
                .withStandardDeviationV(2.93)
                .withRedundantV(true)
                .add();

        Generator gen2 = network.getGenerator("GEN2");
        //Setting regulating terminal to gen terminal itself should make "regulatingTerminal" to empty in json
        gen2.setRegulatingTerminal(gen2.getTerminal());
        gen2.newReactiveCapabilityCurve().beginPoint()
                .setP(0)
                .setMinQ(6)
                .setMaxQ(7)
                .endPoint()
                .beginPoint()
                .setP(1)
                .setMaxQ(5)
                .setMinQ(4)
                .endPoint()
                .beginPoint()
                .setP(3)
                .setMinQ(4)
                .setMaxQ(5)
                .endPoint()
                .add();
        gen2.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();
        gen2.newExtension(CoordinatedReactiveControlAdder.class)
                .withQPercent(10.0)
                .add();
        gen2.newExtension(MeasurementsAdder.class).add();
        Measurements<Generator> gen2Measurements = gen2.getExtension(Measurements.class);
        gen2Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(true).setValue(30).add();
        gen2Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(false).setValue(80).add();

        VoltageLevel vlnew2 = p1.newVoltageLevel()
                .setId("VLNEW2")
                .setNominalV(225.0)
                .setTopologyKind(TopologyKind.BUS_BREAKER)
                .add();
        vlnew2.getBusBreakerView().newBus()
                .setId("NNEW2")
                .add();
        vlnew2.setProperty("Country", "FR");

        make3WindingsTransformer(p1, "TWT", ThreeWindingsTransformer::getLeg1, ThreeWindingsTransformer::getLeg3);
        make3WindingsTransformer(p1, "TWT21", ThreeWindingsTransformer::getLeg2, ThreeWindingsTransformer::getLeg1);
        make3WindingsTransformer(p1, "TWT32", ThreeWindingsTransformer::getLeg3, ThreeWindingsTransformer::getLeg2);
        ThreeWindingsTransformer threeWindingsTransformer = network.getThreeWindingsTransformer("TWT");
        threeWindingsTransformer.getLeg1().getTerminal().disconnect();
        threeWindingsTransformer.getLeg2().getTerminal().disconnect();
        threeWindingsTransformer.getLeg3().getTerminal().disconnect();
        ThreeWindingsTransformer threeWindingsTransformer21 = network.getThreeWindingsTransformer("TWT21");
        threeWindingsTransformer21.getLeg1().getTerminal().disconnect();
        threeWindingsTransformer21.getLeg2().getTerminal().disconnect();

        Substation p3 = network.newSubstation()
                .setId("P3")
                .setCountry(Country.FR)
                .setTso("RTE")
                .setGeographicalTags("A")
                .add();
        p3.setProperty("Country", "FR");
        VoltageLevel vlgen3 = p3.newVoltageLevel()
                .setId("VLGEN3")
                .setNominalV(24.0)
                .setTopologyKind(TopologyKind.BUS_BREAKER)
                .add();
        vlgen3.getBusBreakerView().newBus()
                .setId("NGEN3")
                .add();
        Line line3 = network.newLine()
                .setId("LINE3")
                .setVoltageLevel1("VLGEN")
                .setBus1("NGEN")
                .setConnectableBus1("NGEN")
                .setVoltageLevel2("VLGEN3")
                .setBus2("NGEN3")
                .setConnectableBus2("NGEN3")
                .setR(3.0)
                .setX(33.0)
                .setG1(0.0)
                .setB1(386E-6 / 2)
                .setG2(0.0)
                .setB2(386E-6 / 2)
                .add();
        line3.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        line3.newExtension(ConnectablePositionAdder.class)
                .newFeeder1()
                .withName("feederName1")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .newFeeder2()
                .withName("feederName2")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.BOTTOM).add()
                .add();
        line3.getTerminal1().setP(200.);
        line3.getTerminal2().setP(100.);
        line3.getTerminal1().disconnect();
        line3.getTerminal2().disconnect();
        line3.newExtension(MeasurementsAdder.class).add();
        Measurements<Line> line3Measurements = line3.getExtension(Measurements.class);
        line3Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setSide(ThreeSides.ONE).setValid(true).setValue(11).add();
        line3Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setSide(ThreeSides.ONE).setValid(false).setValue(24).add();
        line3Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setSide(ThreeSides.TWO).setValid(true).setValue(45).add();
        line3.newExtension(BranchObservabilityAdder.class)
                .withStandardDeviationP1(23.31)
                .withRedundantP1(true)
                .withStandardDeviationQ1(23.25)
                .withRedundantQ1(true)
                .withStandardDeviationP2(23.31)
                .withRedundantP2(true)
                .withStandardDeviationQ2(23.25)
                .withRedundantQ2(true)
                .withObservable(true)
                .add();

        line3.newOperationalLimitsGroup1("group1").newCurrentLimits()
            .setPermanentLimit(220.0)
            .beginTemporaryLimit()
            .setName("temporary1")
            .setAcceptableDuration(100)
            .setValue(50.)
            .setFictitious(false)
            .endTemporaryLimit()
            .beginTemporaryLimit()
            .setName("temporary2")
            .setAcceptableDuration(150)
            .setValue(70.)
            .setFictitious(false)
            .endTemporaryLimit()
            .add();
        line3.setSelectedOperationalLimitsGroup1("group1");

        Substation p6 = network.newSubstation()
                .setId("P6")
                .setCountry(Country.FR)
                .setTso("RTE")
                .setGeographicalTags("A")
                .add();
        VoltageLevel vlgen6 = p6.newVoltageLevel()
                .setId("VLGEN6")
                .setNominalV(24.0)
                .setTopologyKind(TopologyKind.BUS_BREAKER)
                .add();
        // No VoltageLevelInvalidity implementation is available for network-store
        extensionUtilsMock.when(() -> ExtensionUtils.toVoltageLevelInvalidityType(argThat(vl -> vl != null && "VLGEN6".equals(vl.getId()))))
                .thenReturn(Optional.of(VoltageLevelInvalidity.InvalidityType.NOT_FULLY_DESCRIBED));
        vlgen6.getBusBreakerView().newBus()
                .setId("NGEN6")
                .add();
        network.newLine()
                .setId("LINE4")
                .setVoltageLevel1("VLGEN6")
                .setBus1("NGEN6")
                .setConnectableBus1("NGEN6")
                .setVoltageLevel2("VLGEN3")
                .setBus2("NGEN3")
                .setConnectableBus2("NGEN3")
                .setR(3.0)
                .setX(33.0)
                .setG1(0.0)
                .setB1(386E-6 / 2)
                .setG2(0.0)
                .setB2(386E-6 / 2)
                .add();

        Line line4 = network.getLine("LINE4");
        line4.newOperationalLimitsGroup2("group1").newCurrentLimits()
            .setPermanentLimit(220.0)
            .beginTemporaryLimit()
            .setName("temporary1")
            .setAcceptableDuration(100)
            .setValue(50.)
            .setFictitious(false)
            .endTemporaryLimit()
            .beginTemporaryLimit()
            .setName("temporary2")
            .setAcceptableDuration(150)
            .setValue(70.)
            .setFictitious(false)
            .endTemporaryLimit()
            .add();
        line4.setSelectedOperationalLimitsGroup2("group1");
        line4.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        line4.getTerminal1().disconnect();
        Battery b1 = vlnew2.newBattery()
                .setId("BATTERY1")
                .setName("BATTERY1")
                .setMinP(50)
                .setMaxP(70)
                .setTargetP(1)
                .setTargetQ(1)
                .setConnectableBus("NNEW2")
                .add();
        b1.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();
        b1.newMinMaxReactiveLimits().setMinQ(-500)
                .setMaxQ(500)
                .add();
        b1.newExtension(MeasurementsAdder.class).add();
        Measurements<Battery> b1Measurements = b1.getExtension(Measurements.class);
        b1Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(false).setValue(12).add();
        b1Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(true).setValue(44).add();

        b1.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(19.65)
                .withRedundantP(true)
                .withStandardDeviationQ(12.76)
                .withRedundantQ(true)
                .withStandardDeviationV(2.93)
                .withRedundantV(true)
                .add();
        b1.newExtension(BatteryShortCircuitAdder.class)
                .withDirectTransX(1.0)
                .withStepUpTransformerX(2.0)
                .add();
        b1.newExtension(VoltageRegulationAdder.class)
                .withRegulatingTerminal(gen.getTerminal())
                .withTargetV(225.0)
                .withVoltageRegulatorOn(true)
                .add();

        Battery b2 = vlgen3.newBattery()
                .setId("BATTERY2")
                .setName("BATTERY2")
                .setMinP(50)
                .setMaxP(70)
                .setTargetP(1)
                .setTargetQ(1)
                .setConnectableBus("NNEW2")
                .add();
        b2.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();
        b2.newExtension(ActivePowerControlAdder.class).withParticipate(true).withDroop(3).add();
        b2.newExtension(VoltageRegulationAdder.class)
                .withTargetV(200)
                .withRegulatingTerminal(b2.getTerminal())
                .withVoltageRegulatorOn(true)
                .add();
        b2.newReactiveCapabilityCurve().beginPoint()
                .setP(0)
                .setMinQ(6)
                .setMaxQ(7)
                .endPoint()
                .beginPoint()
                .setP(1)
                .setMaxQ(5)
                .setMinQ(4)
                .endPoint()
                .beginPoint()
                .setP(3)
                .setMinQ(4)
                .setMaxQ(5)
                .endPoint()
                .add();
        b2.newExtension(MeasurementsAdder.class).add();
        Measurements<Battery> b2Measurements = b2.getExtension(Measurements.class);
        b2Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(true).setValue(34).add();
        b2Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(true).setValue(84).add();
        //add a voltage level without a substation ID
        network.newVoltageLevel().setId("VL").setName("VL").setNominalV(24.0).setTopologyKind(TopologyKind.BUS_BREAKER).add();
        VoltageLevel vl1 = network.getVoltageLevel("VLGEN");
        BoundaryLine bl = vl1.newBoundaryLine()
                .setId("BL1")
                .setName("BL1")
                .setR(1)
                .setX(2)
                .setB(3)
                .setG(4)
                .setP0(50)
                .setQ0(30)
                .setPairingKey("xnode1")
                .setConnectableBus("NGEN")
                .setBus("NGEN")
                .add();
        bl.getTerminal().setP(45);
        bl.getTerminal().setQ(75);
        bl.newExtension(MeasurementsAdder.class).add();
        Measurements<BoundaryLine> blMeasurements = bl.getExtension(Measurements.class);
        blMeasurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(true).setValue(66).add();
        blMeasurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(false).setValue(77).add();

        bl.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(19.65)
                .withRedundantP(true)
                .withStandardDeviationQ(12.76)
                .withRedundantQ(true)
                .withStandardDeviationV(2.93)
                .withRedundantV(true)
                .add();
        bl.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        BoundaryLine bl2 = vlgen3.newBoundaryLine()
                .setId("BL2")
                .setName("BL2")
                .setR(1)
                .setX(2)
                .setB(3)
                .setG(4)
                .setP0(50)
                .setQ0(30)
                .setPairingKey("xnode1")
                .setConnectableBus("NGEN3")
                .setBus("NGEN3")
                .add();
        bl2.getTerminal().setP(45);
        bl2.getTerminal().setQ(75);
        network.newTieLine()
                .setId("TL1")
                .setName("TL1")
                .setBoundaryLine1("BL1")
                .setBoundaryLine2("BL2")
                .add();
        TieLine tieLine = network.getTieLine("TL1");
        tieLine.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        VscConverterStation vsc1 = vlnew2.newVscConverterStation()
                .setId("VSC1")
                .setName("VSC1")
                .setLossFactor(1)
                .setReactivePowerSetpoint(40)
                .setVoltageRegulatorOn(true)
                .setVoltageSetpoint(150)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        vsc1.newMinMaxReactiveLimits().setMinQ(5).setMaxQ(10).add();
        vsc1.getTerminal().setP(10);
        vsc1.getTerminal().setQ(30);

        VscConverterStation vsc3 = vlnew2.newVscConverterStation()
                .setId("VSC3")
                .setName("VSC3")
                .setLossFactor(1)
                .setReactivePowerSetpoint(40)
                .setVoltageRegulatorOn(false)
                .setVoltageSetpoint(Double.NaN)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        vsc3.newMinMaxReactiveLimits().setMinQ(55).setMaxQ(70).add();
        vsc3.getTerminal().setP(10);
        vsc3.getTerminal().setQ(30);

        VscConverterStation vsc4 = vlnew2.newVscConverterStation()
                .setId("VSC4")
                .setName("VSC4")
                .setLossFactor(1)
                .setReactivePowerSetpoint(40)
                .setVoltageRegulatorOn(false)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        vsc4.newReactiveCapabilityCurve().beginPoint()
                .setP(0)
                .setMinQ(6)
                .setMaxQ(7)
                .endPoint()
                .beginPoint()
                .setP(1)
                .setMaxQ(5)
                .setMinQ(4)
                .endPoint()
                .beginPoint()
                .setP(3)
                .setMinQ(4)
                .setMaxQ(5)
                .endPoint()
                .add();
        vsc4.getTerminal().setP(10);
        vsc4.getTerminal().setQ(30);
        vsc4.newExtension(MeasurementsAdder.class).add();
        Measurements<VscConverterStation> vsc4Measurements = vsc4.getExtension(Measurements.class);
        vsc4Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(false).setValue(16).add();
        vsc4Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(false).setValue(63).add();
        vsc4.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(19.65)
                .withRedundantP(true)
                .withStandardDeviationQ(12.76)
                .withRedundantQ(true)
                .withStandardDeviationV(2.93)
                .withRedundantV(true)
                .add();

        VscConverterStation vsc5 = vlnew2.newVscConverterStation()
                .setId("VSC5")
                .setName("VSC5")
                .setLossFactor(1)
                .setReactivePowerSetpoint(Double.NaN)
                .setVoltageRegulatorOn(true)
                .setVoltageSetpoint(150)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        vsc5.newMinMaxReactiveLimits().setMinQ(40).setMaxQ(45).add();
        vsc5.getTerminal().setP(10);
        vsc5.getTerminal().setQ(30);
        vsc5.newExtension(MeasurementsAdder.class).add();
        Measurements<VscConverterStation> vsc5Measurements = vsc5.getExtension(Measurements.class);
        vsc5Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(true).setValue(88).add();
        vsc5Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(true).setValue(33).add();

        VscConverterStation vsc6 = vlnew2.newVscConverterStation()
                .setId("VSC6")
                .setName("VSC6")
                .setLossFactor(1)
                .setVoltageRegulatorOn(true)
                .setVoltageSetpoint(150)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        vsc6.newReactiveCapabilityCurve().beginPoint()
                .setP(0)
                .setMinQ(6)
                .setMaxQ(7)
                .endPoint()
                .beginPoint()
                .setP(1)
                .setMaxQ(5)
                .setMinQ(4)
                .endPoint()
                .add();
        vsc6.getTerminal().setP(10);
        vsc6.getTerminal().setQ(30);
        vlgen3.newVscConverterStation()
                .setId("VSC2")
                .setName("VSC2")
                .setLossFactor(1)
                .setReactivePowerSetpoint(40)
                .setVoltageRegulatorOn(true)
                .setVoltageSetpoint(150)
                .setConnectableBus("NGEN3")
                .setBus("NGEN3")
                .add()
                .newMinMaxReactiveLimits()
                .setMinQ(25)
                .setMaxQ(66)
                .add();

        vl1.newLccConverterStation()
                .setId("LCC1")
                .setName("LCC1")
                .setLossFactor(1)
                .setPowerFactor(0.5F)
                .setConnectableBus("NGEN")
                .setBus("NGEN")
                .add();

        LccConverterStation lcc2 = vlnew2.newLccConverterStation()
                .setId("LCC2")
                .setName("LCC2")
                .setLossFactor(1)
                .setPowerFactor(0.5F)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        lcc2.getTerminal().setP(110);
        lcc2.getTerminal().setQ(310);
        lcc2.newExtension(MeasurementsAdder.class).add();
        Measurements<LccConverterStation> lcc2Measurements = lcc2.getExtension(Measurements.class);
        lcc2Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(true).setValue(5).add();
        lcc2Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(true).setValue(55).add();
        lcc2.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(19.65)
                .withRedundantP(true)
                .withStandardDeviationQ(12.76)
                .withRedundantQ(true)
                .withStandardDeviationV(2.93)
                .withRedundantV(true)
                .add();

        network.newHvdcLine()
                .setId("HVDC1")
                .setName("HVDC1")
                .setR(1)
                .setMaxP(100)
                .setConvertersMode(HvdcLine.ConvertersMode.SIDE_1_INVERTER_SIDE_2_RECTIFIER)
                .setNominalV(225)
                .setActivePowerSetpoint(500)
                .setConverterStationId1("LCC1")
                .setConverterStationId2("LCC2")
                .add();
        network.newHvdcLine()
                .setId("HVDC3")
                .setName("HVDC3")
                .setR(1)
                .setMaxP(100)
                .setConvertersMode(HvdcLine.ConvertersMode.SIDE_1_INVERTER_SIDE_2_RECTIFIER)
                .setNominalV(225)
                .setActivePowerSetpoint(500)
                .setConverterStationId1("VSC3")
                .setConverterStationId2("VSC4")
                .add();
        network.newHvdcLine()
                .setId("HVDC4")
                .setName("HVDC4")
                .setR(1)
                .setMaxP(100)
                .setConvertersMode(HvdcLine.ConvertersMode.SIDE_1_INVERTER_SIDE_2_RECTIFIER)
                .setNominalV(225)
                .setActivePowerSetpoint(500)
                .setConverterStationId1("VSC5")
                .setConverterStationId2("VSC6")
                .add();

        HvdcLine hvdcLineWithExtension = network.newHvdcLine()
                .setId("HVDC2")
                .setName("HVDC2")
                .setR(1)
                .setMaxP(100)
                .setConvertersMode(HvdcLine.ConvertersMode.SIDE_1_INVERTER_SIDE_2_RECTIFIER)
                .setNominalV(225)
                .setActivePowerSetpoint(500)
                .setConverterStationId1("LCC1")
                .setConverterStationId2("LCC2")
                .add();

        network.newHvdcLine()
                .setId("HVDC5")
                .setName("HVDC5")
                .setR(1)
                .setMaxP(100)
                .setConvertersMode(HvdcLine.ConvertersMode.SIDE_1_INVERTER_SIDE_2_RECTIFIER)
                .setNominalV(225)
                .setActivePowerSetpoint(500)
                .setConverterStationId1("VSC1")
                .setConverterStationId2("VSC2")
                .add();

        hvdcLineWithExtension.newExtension(HvdcOperatorActivePowerRangeAdder.class)
                .withOprFromCS2toCS1(900F)
                .withOprFromCS1toCS2(1000F)
                .add();

        hvdcLineWithExtension.newExtension(HvdcAngleDroopActivePowerControlAdder.class)
                .withP0(190F)
                .withDroop(180F)
                .withEnabled(true)
                .add();
        hvdcLineWithExtension.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
        ShuntCompensator shunt1 = vlnew2.newShuntCompensator()
                .setId("SHUNT1")
                .setName("SHUNT1")
                .newLinearModel()
                .setMaximumSectionCount(8)
                .setBPerSection(5)
                .setGPerSection(2)
                .add()
                .setSectionCount(4)
                .setTargetV(225)
                .setVoltageRegulatorOn(true)
                .setTargetDeadband(10)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        shunt1.getTerminal().setQ(90);
        shunt1.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();
        shunt1.newExtension(MeasurementsAdder.class).add();
        Measurements<ShuntCompensator> shunt1Measurements = shunt1.getExtension(Measurements.class);
        shunt1Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(false).setValue(45).add();
        shunt1.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(19.65)
                .withRedundantP(true)
                .withStandardDeviationQ(12.76)
                .withRedundantQ(true)
                .withStandardDeviationV(2.93)
                .withRedundantV(true)
                .add();

        var shunt2 = vlgen3.newShuntCompensator()
                .setId("SHUNT2")
                .setName("SHUNT2")
                .newLinearModel()
                .setMaximumSectionCount(3)
                .setBPerSection(1)
                .setGPerSection(2)
                .add()
                .setSectionCount(2)
                .setTargetV(225)
                .setVoltageRegulatorOn(true)
                .setTargetDeadband(10)
                .setConnectableBus("NGEN3")
                .setBus("NGEN3")
                .add();
        shunt2.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();

        StaticVarCompensator svc1 = vl1.newStaticVarCompensator()
                .setId("SVC1")
                .setName("SVC1")
                .setRegulating(false)
                .setRegulationMode(StaticVarCompensator.RegulationMode.VOLTAGE)
                .setVoltageSetpoint(200)
                .setReactivePowerSetpoint(100)
                .setBmin(2)
                .setBmax(30)
                .setConnectableBus("NGEN")
                .setBus("NGEN")
                .add();
        svc1.getTerminal().setP(120);
        svc1.getTerminal().setQ(43);
        svc1.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();
        svc1.newExtension(StandbyAutomatonAdder.class)
                .withStandbyStatus(true)
                .withB0(20.0)
                .withHighVoltageSetpoint(224.0)
                .withLowVoltageSetpoint(100.0)
                .withHighVoltageThreshold(200.0)
                .withLowVoltageThreshold(120.0)
                .add();
        svc1.newExtension(MeasurementsAdder.class).add();
        Measurements<StaticVarCompensator> staticVarMeasurements = svc1.getExtension(Measurements.class);
        staticVarMeasurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(false).setValue(58).add();
        svc1.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(19.65)
                .withRedundantP(true)
                .withStandardDeviationQ(12.76)
                .withRedundantQ(true)
                .withStandardDeviationV(2.93)
                .withRedundantV(true)
                .add();

        StaticVarCompensator svc2 = vlnew2.newStaticVarCompensator()
                .setId("SVC2")
                .setName("SVC2")
                .setRegulating(false)
                .setRegulationMode(StaticVarCompensator.RegulationMode.VOLTAGE)
                .setVoltageSetpoint(200)
                .setReactivePowerSetpoint(100)
                .setBmin(2)
                .setBmax(30)
                .setConnectableBus("NNEW2")
                .setBus("NNEW2")
                .add();
        svc2.setRegulatingTerminal(svc2.getTerminal());

        Substation p4 = network.newSubstation()
                .setId("P4")
                .setCountry(Country.FR)
                .setTso("RTE")
                .setGeographicalTags("A")
                .add();
        VoltageLevel vlgen4 = p4.newVoltageLevel()
                .setId("VLGEN4")
                .setNominalV(24.0)
                .setTopologyKind(TopologyKind.NODE_BREAKER)
                .add();
        BusbarSection bbs4 = vlgen4.getNodeBreakerView().newBusbarSection()
                .setId("NGEN4")
                .setName("NGEN4")
                .setNode(0)
                .add();
        bbs4.newExtension(MeasurementsAdder.class).add();
        Measurements<BusbarSection> bbs4Measurements = bbs4.getExtension(Measurements.class);
        bbs4Measurements.newMeasurement().setType(Measurement.Type.VOLTAGE).setValid(true).setValue(385.).add();
        bbs4Measurements.newMeasurement().setType(Measurement.Type.ANGLE).setValid(false).setValue(0.5).add();

        vlgen4.getNodeBreakerView()
                .getBusbarSection("NGEN4")
                .newExtension(BusbarSectionPositionAdder.class)
                .withBusbarIndex(1)
                .withSectionIndex(2)
                .add();
        Substation p5 = network.newSubstation()
                .setId("P5")
                .setCountry(Country.FR)
                .setTso("RTE")
                .setGeographicalTags("A")
                .add();
        VoltageLevel vlgen5 = p5.newVoltageLevel()
                .setId("VLGEN5")
                .setNominalV(24.0)
                .setHighVoltageLimit(30)
                .setLowVoltageLimit(20)
                .setTopologyKind(TopologyKind.NODE_BREAKER)
                .add();
        vlgen5.getNodeBreakerView().newBusbarSection()
                .setId("NGEN5")
                .setName("NGEN5")
                .setNode(0)
                .add();
        vlgen5.newExtension(IdentifiableShortCircuitAdder.class).withIpMin(0.0).withIpMax(100.0).add();
        vlgen5.getNodeBreakerView()
                .getBusbarSection("NGEN5")
                .newExtension(BusbarSectionPositionAdder.class)
                .withBusbarIndex(1)
                .withSectionIndex(2)
                .add();
        vlgen5.getNodeBreakerView().newBusbarSection()
                .setId("NGEN5_2_1")
                .setName("NGEN5_2_1")
                .setNode(1)
                .add();
        vlgen5.getNodeBreakerView()
                .getBusbarSection("NGEN5_2_1")
                .newExtension(BusbarSectionPositionAdder.class)
                .withBusbarIndex(2)
                .withSectionIndex(1)
                .add();
        vlgen5.getNodeBreakerView().newBusbarSection()
                .setId("NGEN5_2_2")
                .setName("NGEN5_2_2")
                .setNode(0)
                .add();
        vlgen5.getNodeBreakerView()
                .getBusbarSection("NGEN5_2_2")
                .newExtension(BusbarSectionPositionAdder.class)
                .withBusbarIndex(2)
                .withSectionIndex(2)
                .add();

        // Create a connected shunt compensator on a NODE_BREAKER voltage level
        ShuntCompensator shunt4 = vlgen4.newShuntCompensator().setId("SHUNT_VLNB")
                .setName("SHUNT_VLNB")
                .newLinearModel()
                .setMaximumSectionCount(3)
                .setBPerSection(1)
                .setGPerSection(2)
                .add()
                .setSectionCount(2)
                .setTargetV(225)
                .setVoltageRegulatorOn(true)
                .setTargetDeadband(10)
                .setNode(2)
                .add();
        shunt4.newExtension(MeasurementsAdder.class).add();
        Measurements<ShuntCompensator> shunt4Measurements = shunt4.getExtension(Measurements.class);
        shunt4Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(true).setValue(69).add();

        // Create a nonLinear shunt compensator on a NODE_BREAKER voltage level
        vlgen4.newShuntCompensator().setId("SHUNT_NON_LINEAR")
                .setName("SHUNT_NON_LINEAR")
                .newNonLinearModel()
                .beginSection()
                .setB(1.)
                .setG(2.)
                .endSection()
                .beginSection()
                .setB(3.)
                .setG(4.)
                .endSection()
                .add()
                .setSectionCount(2)
                .setTargetV(225)
                .setVoltageRegulatorOn(true)
                .setTargetDeadband(10)
                .setNode(3)
                .add();
        createSwitch(vlgen4, "VL4_BBS_SHUNT_DISCONNECTOR", SwitchKind.DISCONNECTOR, false, 0, 1);
        createSwitch(vlgen4, "VL4_SHUNT_BREAKER", SwitchKind.BREAKER, false, 1, 2);

        Load load1 = vlnew2.newLoad().setId("LOAD_WITH_NULL_NAME").setBus("NNEW2").setConnectableBus("NNEW2").setP0(600.0).setQ0(200.0).setName(null).add();
        load1.newExtension(MeasurementsAdder.class).add();
        Measurements<Load> load1Measurements = load1.getExtension(Measurements.class);
        load1Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(false).setValue(87).add();
        load1Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(false).setValue(74).add();
        load1.newExtension(InjectionObservabilityAdder.class)
                .withObservable(true)
                .withStandardDeviationP(22.31)
                .withRedundantP(true)
                .withStandardDeviationQ(22.01)
                .withRedundantQ(true)
                .withStandardDeviationV(2.64)
                .withRedundantV(true)
                .add();

        Load load2 = vlnew2.newLoad().setId("LOAD_ID").setBus("NNEW2").setConnectableBus("NNEW2").setP0(600.0).setQ0(200.0).setName("LOAD_NAME").add();
        load2.newExtension(MeasurementsAdder.class).add();
        Measurements<Load> load2Measurements = load2.getExtension(Measurements.class);
        load2Measurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setValid(true).setValue(17).add();
        load2Measurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setValid(true).setValue(91).add();

        Load load = network.getLoad("LOAD");
        load.setProperty("Country", "FR");
        load.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();

        VoltageLevel vlgen7 = p5.newVoltageLevel()
                .setId("VLGEN7")
                .setNominalV(24.0)
                .setHighVoltageLimit(30)
                .setLowVoltageLimit(20)
                .setTopologyKind(TopologyKind.NODE_BREAKER)
                .add();
        vlgen7.getNodeBreakerView().newBusbarSection()
                .setId("NGEN7")
                .setName("NGEN7")
                .setNode(0)
                .add();
        createSwitch(vlgen4, "b4", SwitchKind.DISCONNECTOR, false, 0, 10);
        createSwitch(vlgen4, "br11", SwitchKind.BREAKER, false, 10, 11);
        createSwitch(vlgen7, "b5", SwitchKind.DISCONNECTOR, false, 0, 1);
        createSwitch(vlgen7, "br21", SwitchKind.BREAKER, false, 1, 2);
        network.newLine()
                .setId("LINE7")
                .setVoltageLevel1("VLGEN4")
                .setNode1(11)
                .setVoltageLevel2("VLGEN7")
                .setNode2(2)
                .setR(3.0)
                .setX(33.0)
                .setG1(0.0)
                .setB1(386E-6 / 2)
                .setG2(0.0)
                .setB2(386E-6 / 2)
                .add();
        Line line7 = network.getLine("LINE7");
        line7.newExtension(ConnectablePositionAdder.class)
                .newFeeder1()
                .withName("LINE7_Side_VLGEN4")
                .withOrder(5)
                .withDirection(ConnectablePosition.Direction.BOTTOM).add()
                .newFeeder2()
                .withName("LINE7_Side_VLGEN8")
                .withOrder(3)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();

        // Add new variant
        network.getVariantManager().cloneVariant(VariantManagerConstants.INITIAL_VARIANT_ID, VARIANT_ID);
        network.getVariantManager().setWorkingVariant(VARIANT_ID);

        // Disconnect shunt compensator "SHUNT_VLNB" in variant VARIANT_ID to test SJB retrieval even if equipment disconnected
        network.getSwitch("VL4_SHUNT_BREAKER").setOpen(true);

        // Create a shunt compensator only in variant VARIANT_ID
        ShuntCompensator shunt3 = vlgen3.newShuntCompensator()
                .setId("SHUNT3")
                .setName("SHUNT3")
                .newLinearModel()
                .setMaximumSectionCount(3)
                .setBPerSection(1)
                .setGPerSection(2)
                .add()
                .setSectionCount(2)
                .setTargetV(225)
                .setVoltageRegulatorOn(true)
                .setTargetDeadband(10)
                .setConnectableBus("NGEN3")
                .setBus("NGEN3")
                .add();
        shunt3.getTerminal().setQ(90);
        shunt3.newExtension(ConnectablePositionAdder.class)
                .newFeeder()
                .withName("feederName")
                .withOrder(0)
                .withDirection(ConnectablePosition.Direction.TOP).add()
                .add();

        network.getVariantManager().setWorkingVariant(VariantManagerConstants.INITIAL_VARIANT_ID);

        // Add new variant 2
        network.getVariantManager().cloneVariant(VariantManagerConstants.INITIAL_VARIANT_ID, VARIANT_ID_2);
        network.getVariantManager().setWorkingVariant(VARIANT_ID_2);

        // Create a new substation outside of France in variant VARIANT_ID_2 to test a network with multi-countries
        network.newSubstation()
                .setId("AF_P1")
                .setCountry(Country.AF)
                .setTso("RTE")
                .add();
        network.newVoltageLevel()
                .setId("AF_VL")
                .setNominalV(400.0)
                .setTopologyKind(TopologyKind.BUS_BREAKER)
                .add();

        network.getVariantManager().setWorkingVariant(VariantManagerConstants.INITIAL_VARIANT_ID);

        Network network2 = NetworkTest1Factory.create(NETWORK_2_UUID.toString());
        // add P on generator and loads on voltageLevel1 to test buses view
        AtomicInteger i = new AtomicInteger();
        network2.getGeneratorStream().forEach(generator -> {
            i.getAndIncrement();
            generator.getTerminal().setP(10 * i.get());
        });
        AtomicInteger j = new AtomicInteger();
        network2.getLoadStream().forEach(loadEquipment -> {
            j.getAndIncrement();
            loadEquipment.getTerminal().setP(5 * j.get());
        });

        // Add Observability Area extension for bus test
        network2.getVoltageLevel("n9828181c-7977-4592-ba19-008976e4254e_voltageLevel1").newExtension(ObservabilityAreaAdder.class)
                .withObservabilityAreaByBusViewBus("n9828181c-7977-4592-ba19-008976e4254e_voltageLevel1_0", 1, ObservabilityArea.ObservabilityStatus.OBSERVABLE)
                .add();

        Mockito.verifyNoInteractions(networkStoreService);
        given(networkStoreService.getNetwork(NETWORK_UUID, PreloadingStrategy.ALL_COLLECTIONS_NEEDED_FOR_BUS_VIEW)).willReturn(network);
        given(networkStoreService.getNetwork(NOT_FOUND_NETWORK_ID,
                PreloadingStrategy.ALL_COLLECTIONS_NEEDED_FOR_BUS_VIEW)).willThrow(new PowsyblException("Network " + NOT_FOUND_NETWORK_ID + " not found"));
        given(networkStoreService.getNetwork(NETWORK_UUID, PreloadingStrategy.COLLECTION)).willReturn(network);
        given(networkStoreService.getNetwork(NETWORK_UUID, PreloadingStrategy.NONE)).willReturn(network);
        given(networkStoreService.getNetwork(NOT_FOUND_NETWORK_ID, PreloadingStrategy.COLLECTION)).willThrow(new PowsyblException("Network " + NOT_FOUND_NETWORK_ID + " not found"));
        given(networkStoreService.getNetwork(NOT_FOUND_NETWORK_ID, PreloadingStrategy.NONE)).willThrow(new PowsyblException("Network " + NOT_FOUND_NETWORK_ID + " not found"));
        given(networkStoreService.getNetwork(NETWORK_2_UUID, PreloadingStrategy.COLLECTION)).willReturn(network2);
        given(networkStoreService.getNetwork(NETWORK_2_UUID, PreloadingStrategy.NONE)).willReturn(network2);
    }

    @AfterEach
    void closeMocks() {
        extensionUtilsMock.close();
    }

    @AfterAll
    static void tearDown() {
        Mockito.validateMockitoUsage();
    }

    public static void createSwitch(VoltageLevel vl, String id, SwitchKind kind, boolean open, int node1, int node2) {
        vl.getNodeBreakerView().newSwitch()
                .setId(id)
                .setName(id)
                .setKind(kind)
                .setRetained(kind.equals(SwitchKind.BREAKER))
                .setOpen(open)
                .setFictitious(false)
                .setNode1(node1)
                .setNode2(node2)
                .add();
    }

    private static void make3WindingsTransformer(Substation p1, String id,
                                                 Function<ThreeWindingsTransformer, ThreeWindingsTransformer.Leg> getPhaseLeg,
                                                 Function<ThreeWindingsTransformer, ThreeWindingsTransformer.Leg> getRatioLeg) {
        ThreeWindingsTransformer threeWindingsTransformer = p1.newThreeWindingsTransformer()
                .setId(id)
                .setName(id)
                .setRatedU0(234)
                .newLeg1()
                .setVoltageLevel("VLHV1")
                .setBus("NHV1")
                .setR(45)
                .setX(35)
                .setG(25)
                .setB(15)
                .setRatedU(5)
                .add()
                .newLeg2()
                .setVoltageLevel("VLNEW2")
                .setBus("NNEW2")
                .setR(47)
                .setX(37)
                .setG(27)
                .setB(17)
                .setRatedU(7)
                .add()
                .newLeg3()
                .setVoltageLevel("VLGEN")
                .setBus("NGEN")
                .setR(49)
                .setX(39)
                .setG(29)
                .setB(19)
                .setRatedU(9)
                .add()
                .add();
        threeWindingsTransformer.getTerminal(ThreeSides.ONE).setP(375);
        threeWindingsTransformer.getTerminal(ThreeSides.TWO).setP(225);
        threeWindingsTransformer.getTerminal(ThreeSides.THREE).setP(200);
        threeWindingsTransformer.getTerminal(ThreeSides.ONE).setQ(48);
        threeWindingsTransformer.getTerminal(ThreeSides.TWO).setQ(28);
        threeWindingsTransformer.getTerminal(ThreeSides.THREE).setQ(18);

        getPhaseLeg.apply(threeWindingsTransformer).newPhaseTapChanger()
                .setLowTapPosition(0)
                .setTapPosition(1)
                .setRegulating(true)
                .setRegulationMode(PhaseTapChanger.RegulationMode.CURRENT_LIMITER)
                .setRegulationValue(25)
                .setRegulationTerminal(threeWindingsTransformer.getTerminal(ThreeSides.ONE))
                .setTargetDeadband(22)
                .beginStep()
                .setAlpha(-10)
                .setRho(0.99)
                .setR(1.)
                .setX(4.)
                .setG(0.5)
                .setB(1.5)
                .endStep()
                .beginStep()
                .setAlpha(0)
                .setRho(1)
                .setR(1.1)
                .setX(4.1)
                .setG(0.6)
                .setB(1.6)
                .endStep()
                .beginStep()
                .setAlpha(10)
                .setRho(1.01)
                .setR(1.2)
                .setX(4.2)
                .setG(0.7)
                .setB(1.7)
                .endStep()
                .add();
        getRatioLeg.apply(threeWindingsTransformer).newRatioTapChanger()
                .setLowTapPosition(0)
                .setTapPosition(2)
                .setRegulating(false)
                .setRegulationTerminal(threeWindingsTransformer.getTerminal(ThreeSides.ONE))
                .setTargetDeadband(22)
                .setTargetV(220)
                .beginStep()
                .setRho(0.99)
                .setR(1.)
                .setX(4.)
                .setG(0.5)
                .setB(1.5)
                .endStep()
                .beginStep()
                .setRho(1)
                .setR(1.1)
                .setX(4.1)
                .setG(0.6)
                .setB(1.6)
                .endStep()
                .beginStep()
                .setRho(1.01)
                .setR(1.2)
                .setX(4.2)
                .setG(0.7)
                .setB(1.7)
                .endStep()
                .add();

        getPhaseLeg.apply(threeWindingsTransformer)
                .newCurrentLimits()
                .setPermanentLimit(25)
                .add();
        getRatioLeg.apply(threeWindingsTransformer)
                .newCurrentLimits()
                .setPermanentLimit(54)
                .add();

        threeWindingsTransformer.newExtension(MeasurementsAdder.class).add();
        Measurements<ThreeWindingsTransformer> trfMeasurements = threeWindingsTransformer.getExtension(Measurements.class);
        trfMeasurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setSide(ThreeSides.ONE).setValid(false).setValue(3).add();
        trfMeasurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setSide(ThreeSides.ONE).setValid(true).setValue(13).add();
        trfMeasurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setSide(ThreeSides.TWO).setValid(false).setValue(23).add();
        trfMeasurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setSide(ThreeSides.TWO).setValid(false).setValue(33).add();
        trfMeasurements.newMeasurement().setType(Measurement.Type.ACTIVE_POWER).setSide(ThreeSides.THREE).setValid(true).setValue(43).add();
        trfMeasurements.newMeasurement().setType(Measurement.Type.REACTIVE_POWER).setSide(ThreeSides.THREE).setValid(true).setValue(53).add();

        threeWindingsTransformer.newExtension(DiscreteMeasurementsAdder.class).add();
        DiscreteMeasurements<ThreeWindingsTransformer> trfDiscreteMeasurements = threeWindingsTransformer.getExtension(DiscreteMeasurements.class);
        trfDiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.RATIO_TAP_CHANGER_1).setValid(true).setValue(
                14).add();
        trfDiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.PHASE_TAP_CHANGER_2).setValid(false).setValue(
                4).add();
        trfDiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.RATIO_TAP_CHANGER_3).setValid(false).setValue(
                12).add();
        trfDiscreteMeasurements.newDiscreteMeasurement().setType(DiscreteMeasurement.Type.TAP_POSITION).setTapChanger(DiscreteMeasurement.TapChanger.PHASE_TAP_CHANGER_3).setValid(true).setValue(
                17).add();
        threeWindingsTransformer.newExtension(OperatingStatusAdder.class).withStatus(OperatingStatus.Status.PLANNED_OUTAGE).add();
    }

    private static String resourceToString(String resource) throws IOException {
        return new String(ByteStreams.toByteArray(NetworkMapControllerTest.class.getResourceAsStream(resource)), StandardCharsets.UTF_8);
    }

    private void succeedingTestGettingFeederBaysInfos(UUID networkUuid, String variantId, String voltageLevelId, String expectedJson) throws Exception {
        MvcResult res = mvc.perform(get("/v1/networks/{networkUuid}/voltage-levels/{voltageLevelId}/feeder-bays", networkUuid, voltageLevelId)
                        .queryParam(QUERY_PARAM_VARIANT_ID, variantId))
                .andExpect(status().isOk())
                .andReturn();
        JSONAssert.assertEquals(expectedJson, res.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void succeedingTestGettingBusBarSectionsInfos(UUID networkUuid, String variantId, String voltageLevelId, String expectedJson) throws Exception {
        MvcResult res = mvc.perform(get("/v1/networks/{networkUuid}/voltage-levels/{voltageLevelId}/bus-bar-sections", networkUuid, voltageLevelId)
                        .queryParam(QUERY_PARAM_VARIANT_ID, variantId))
                .andExpect(status().isOk())
                .andReturn();
        JSONAssert.assertEquals(expectedJson, res.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void succeedingTestGettingSwitchesInfos(UUID networkUuid, String variantId, String voltageLevelId, String expectedJson) throws Exception {
        MvcResult res = mvc.perform(get("/v1/networks/{networkUuid}/voltage-levels/{voltageLevelId}/switches", networkUuid, voltageLevelId)
                        .queryParam(QUERY_PARAM_VARIANT_ID, variantId))
                .andExpect(status().isOk())
                .andReturn();
        JSONAssert.assertEquals(expectedJson, res.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void succeedingTestForElementInfosWithElementId(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, String elementId, String expectedJson) throws Exception {
        MvcResult res = mvc.perform(get("/v1/networks/{networkUuid}/elements/{elementId}", networkUuid, elementId)
                        .queryParam(QUERY_PARAM_VARIANT_ID, variantId)
                        .queryParam(QUERY_PARAM_ELEMENT_TYPE, elementType.name())
                        .queryParam(QUERY_PARAM_INFO_TYPE, infoType.name())
                )
                .andExpect(status().isOk())
                .andReturn();
        JSONAssert.assertEquals(expectedJson, res.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void succeedingTestForElementInfosWithElementIdAndIccByBusId(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, String elementId, Map<String,
            Double> iccByBusId, String expectedJson) throws Exception {
        MvcResult res = mvc.perform(get("/v1/networks/{networkUuid}/elements/{elementId}", networkUuid, elementId)
                .queryParam(QUERY_PARAM_VARIANT_ID, variantId)
                .queryParam(QUERY_PARAM_ELEMENT_TYPE, elementType.name())
                .queryParam(QUERY_PARAM_INFO_TYPE, infoType.name())
                .queryParam(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_BUS_ID_TO_ICC_VALUES), URLEncoder.encode(objectMapper.writeValueAsString(iccByBusId), StandardCharsets.UTF_8))
            )
            .andExpect(status().isOk())
            .andReturn();
        JSONAssert.assertEquals(expectedJson, res.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void succeedingTestForBranchOr3WTVoltageLevelId(UUID networkUuid, String variantId, String equipmentId, ThreeSides side, String expectedResult) throws Exception {
        MvcResult res = mvc.perform(get("/v1/networks/{networkUuid}/branch-or-3wt/{equipmentId}/voltage-level-id", networkUuid, equipmentId)
                        .queryParam(QUERY_PARAM_VARIANT_ID, variantId)
                         .queryParam(QUERY_PARAM_SIDE, side.name())
                )
                .andExpect(status().isOk())
                .andReturn();

        Assertions.assertEquals(expectedResult, res.getResponse().getContentAsString());

    }

    private void succeedingTestForElementInfosInDc(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, String elementId, double dcPowerFactor,
            String expectedJson) throws Exception {
        MvcResult mvcResult = mvc.perform(get("/v1/networks/{networkUuid}/elements/{elementId}", networkUuid, elementId)
                .queryParam(QUERY_PARAM_VARIANT_ID, variantId)
                .queryParam(QUERY_PARAM_ELEMENT_TYPE, elementType.name())
                .queryParam(QUERY_PARAM_INFO_TYPE, infoType.name())
                .queryParam(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_DC_POWER_FACTOR), Double.toString(dcPowerFactor))
            )
            .andExpect(status().isOk())
            .andReturn();

        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void notFoundTestForElementInfos(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, String elementId) throws Exception {
        mvc.perform(get("/v1/networks/{networkUuid}/elements/{elementId}", networkUuid, elementId)
                        .queryParam(QUERY_PARAM_VARIANT_ID, variantId)
                        .queryParam(QUERY_PARAM_ELEMENT_TYPE, elementType.name())
                        .queryParam(QUERY_PARAM_INFO_TYPE, infoType.name())
                )
                .andExpect(status().isNotFound());
    }

    private void succeedingTestForElementsInfos(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> substationsIds, String expectedJson) throws Exception {
        succeedingTestForElementsInfos(networkUuid, variantId, elementType, infoType, substationsIds, expectedJson, null, true);
    }

    private void succeedingTestForElementsInfos(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> substationsIds, String expectedJson,
            List<Double> nominalVoltages) throws Exception {
        succeedingTestForElementsInfos(networkUuid, variantId, elementType, infoType, substationsIds, expectedJson, nominalVoltages, true);
    }

    private void succeedingTestForElementsInfos(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> substationsIds, String expectedJson,
            List<Double> nominalVoltages, boolean withOptionalLoading) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        queryParams.add(QUERY_PARAM_INFO_TYPE, infoType.name());
        queryParams.add(QUERY_PARAM_ELEMENT_TYPE, elementType.name());
        if (nominalVoltages != null && !nominalVoltages.isEmpty()) {
            List<String> nominalVoltageStrings = nominalVoltages.stream()
                    .map(String::valueOf)
                    .toList();
            queryParams.addAll(QUERY_PARAM_NOMINAL_VOLTAGES, nominalVoltageStrings);
        }
        if (withOptionalLoading) {
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS), String.valueOf(true));
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_REGULATING_TERMINALS), String.valueOf(true));
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_BUS), String.valueOf(true));
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_NETWORK_COMPONENTS), String.valueOf(true));
        }
        MvcResult mvcResult = mvc.perform(post("/v1/networks/{networkUuid}/elements", networkUuid)
                        .queryParams(queryParams)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(substationsIds))
                )
                .andExpect(status().isOk())
                .andReturn();
        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void notFoundTestForElementsInfos(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> substationsIds) throws Exception {
        notFoundTestForElementsInfos(networkUuid, variantId, elementType, infoType, substationsIds, null);
    }

    private void notFoundTestForElementsInfos(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> substationsIds,
            List<Double> nominalVoltages) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        queryParams.add(QUERY_PARAM_INFO_TYPE, infoType.name());
        queryParams.add(QUERY_PARAM_ELEMENT_TYPE, elementType.name());

        if (nominalVoltages != null && !nominalVoltages.isEmpty()) {
            List<String> nominalVoltageStrings = nominalVoltages.stream()
                    .map(String::valueOf)
                    .toList();
            queryParams.addAll(QUERY_PARAM_NOMINAL_VOLTAGES, nominalVoltageStrings);
        }

        mvc.perform(post("/v1/networks/{networkUuid}/elements", networkUuid)
                        .queryParams(queryParams)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(substationsIds))
                )
                .andExpect(status().isNotFound());
    }

    private void succeedingTestForElementsInfosByIds(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> elementIds, String expectedJson) throws Exception {
        succeedingTestForElementsInfosByIds(networkUuid, variantId, elementType, infoType, elementIds, expectedJson, true);
    }

    private void succeedingTestForElementsInfosByIds(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> elementIds, String expectedJson,
            boolean withOptionalLoading) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        if (variantId != null) {
            queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        }
        queryParams.add(QUERY_PARAM_ELEMENT_TYPE, elementType.name());
        queryParams.add(QUERY_PARAM_INFO_TYPE, infoType.name());
        if (withOptionalLoading) {
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS), String.valueOf(true));
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_REGULATING_TERMINALS), String.valueOf(true));
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_BUS), String.valueOf(true));
            queryParams.add(String.format(QUERY_FORMAT_ADDITIONAL_PARAMS, QUERY_PARAM_LOAD_NETWORK_COMPONENTS), String.valueOf(true));
        }

        MvcResult mvcResult = mvc.perform(post("/v1/networks/{networkUuid}/elements-by-ids", networkUuid)
                        .queryParams(queryParams)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elementIds)))
                .andExpect(status().isOk())
                .andReturn();
        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void notFoundTestForElementsInfosByIds(UUID networkUuid, String variantId, ElementType elementType, InfoType infoType, List<String> elementIds) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        if (variantId != null) {
            queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        }
        queryParams.add(QUERY_PARAM_ELEMENT_TYPE, elementType.name());
        queryParams.add(QUERY_PARAM_INFO_TYPE, infoType.name());

        mvc.perform(post("/v1/networks/{networkUuid}/elements-by-ids", networkUuid)
                        .queryParams(queryParams)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elementIds)))
                .andExpect(status().isNotFound());
    }

    private void succeedingTestForElementsIds(UUID networkUuid, String variantId, String expectedJson, ElementType elementType, List<String> substationsIds,
            List<Double> nominalVoltages) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        queryParams.add(QUERY_PARAM_ELEMENT_TYPE, elementType.name());
        if (nominalVoltages != null && !nominalVoltages.isEmpty()) {
            List<String> nominalVoltageStrings = nominalVoltages.stream()
                    .map(String::valueOf)
                    .toList();
            queryParams.addAll(QUERY_PARAM_NOMINAL_VOLTAGES, nominalVoltageStrings);
        }
        MvcResult mvcResult = mvc.perform(post("/v1/networks/{networkUuid}/elements-ids", networkUuid)
                .queryParams(queryParams)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(substationsIds)))
                .andExpect(status().isOk())
                .andReturn();
        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void notFoundTestForElementsIds(UUID networkUuid, String variantId, ElementType elementType, List<String> substationsIds, List<Double> nominalVoltages) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        queryParams.add(QUERY_PARAM_ELEMENT_TYPE, elementType.name());
        if (nominalVoltages != null && !nominalVoltages.isEmpty()) {
            List<String> nominalVoltageStrings = nominalVoltages.stream()
                    .map(String::valueOf)
                    .toList();
            queryParams.addAll(QUERY_PARAM_NOMINAL_VOLTAGES, nominalVoltageStrings);
        }
        mvc.perform(post("/v1/networks/{networkUuid}/elements-ids", networkUuid)
                .queryParams(queryParams)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(substationsIds)))
                .andExpect(status().isNotFound());
    }

    private void succeedingTestForAllEquipmentsInfos(UUID networkUuid, String variantId, List<String> substationsIds, String expectedJson, boolean withOptionalLoading) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        if (substationsIds != null) {
            queryParams.addAll(QUERY_PARAM_SUBSTATION_ID, substationsIds);
        }
        queryParams.add(QUERY_PARAM_INFO_TYPE, InfoType.TAB.toString());
        Map<String, Map<String, String>> body;
        if (withOptionalLoading) {
            body = Map.of(
                String.valueOf(ElementType.BRANCH), Map.of(QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS, String.valueOf(true), QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.LINE), Map.of(QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS, String.valueOf(true), QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.TWO_WINDINGS_TRANSFORMER), Map.of(QUERY_PARAM_LOAD_OPERATIONAL_LIMIT_GROUPS, String.valueOf(true), QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.GENERATOR), Map.of(QUERY_PARAM_LOAD_REGULATING_TERMINALS, String.valueOf(true), QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.BATTERY), Map.of(QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.LOAD), Map.of(QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.SHUNT_COMPENSATOR), Map.of(QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.STATIC_VAR_COMPENSATOR), Map.of(QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.BUSBAR_SECTION), Map.of(QUERY_PARAM_LOAD_BUS, String.valueOf(true)),
                String.valueOf(ElementType.BUS), Map.of(QUERY_PARAM_LOAD_NETWORK_COMPONENTS, String.valueOf(true))
            );
        } else {
            body = Map.of();
        }
        MvcResult mvcResult = mvc.perform(post("/v1/networks/{networkUuid}/all",
                networkUuid).queryParams(queryParams).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andReturn();
        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void succeedingTestForAllEquipmentsInfos(UUID networkUuid, String variantId, List<String> substationsIds, String expectedJson) throws Exception {
        succeedingTestForAllEquipmentsInfos(networkUuid, variantId, substationsIds, expectedJson, true);
    }

    private void notFoundTestForAllEquipmentsInfos(UUID networkUuid, String variantId, List<String> substationsIds) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        if (!substationsIds.isEmpty()) {
            queryParams.addAll(QUERY_PARAM_SUBSTATION_ID, substationsIds);
        }
        mvc.perform(post("/v1/networks/{networkUuid}/all", networkUuid).queryParams(queryParams).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(Map.of())))
            .andExpect(status().isNotFound());
    }

    private void succeedingTestForEquipmentsInfos(UUID networkUuid, String variantId, String equipmentPath, List<String> substationsIds, String expectedJson) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        if (substationsIds != null) {
            queryParams.addAll(QUERY_PARAM_SUBSTATION_ID, substationsIds);
        }
        queryParams.add(QUERY_PARAM_INFO_TYPE, InfoType.TAB.toString());
        MvcResult mvcResult = mvc.perform(get("/v1/networks/{networkUuid}/{equipmentPath}", networkUuid, equipmentPath).queryParams(queryParams))
            .andExpect(status().isOk())
            .andReturn();

        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.NON_EXTENSIBLE);
    }

    private void shouldNotExistBranchOr3WTVoltageLevelId(UUID networkUuid, String variantId, ThreeSides side, String equipmentId) throws Exception {
        mvc.perform(get("/v1/networks/{networkUuid}/branch-or-3wt/{equipmentId}/voltage-level-id", networkUuid, equipmentId)
                        .queryParam(QUERY_PARAM_VARIANT_ID, variantId)
                        .queryParam(QUERY_PARAM_SIDE, side.name())
                )
                .andExpect(status().isNoContent());
    }

    private void failingBusOrBusbarSectionTest(String equipments, UUID networkUuid, String voltageLevelId, String variantId) throws Exception {
        mvc.perform(get(buildUrlEquipments(equipments, variantId), networkUuid, voltageLevelId))
                .andExpect(status().isNotFound());
    }

    private static String buildUrlHvdcWithShuntCompensators(String variantId) {
        StringBuffer url = new StringBuffer("/v1/networks/{networkUuid}/hvdc-lines/{hvdcId}/shunt-compensators");
        if (variantId != null) {
            url.append("?variantId=" + variantId);
        }
        return url.toString();
    }

    private void succeedingHvdcWithShuntCompensatorsTest(UUID networkUuid, String hvdcId, String variantId, String expectedJson) throws Exception {
        MvcResult res = mvc.perform(get(buildUrlHvdcWithShuntCompensators(variantId), networkUuid, hvdcId))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();
        JSONAssert.assertEquals(res.getResponse().getContentAsString(), expectedJson, JSONCompareMode.NON_EXTENSIBLE);
    }

    private void succeedingEquipmentsTest(String equipments, UUID networkUuid, String voltageLevelId, String variantId, String expectedJson) throws Exception {
        MvcResult res = mvc.perform(get(buildUrlEquipments(equipments, variantId), networkUuid, voltageLevelId))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();
        JSONAssert.assertEquals(res.getResponse().getContentAsString(), expectedJson, JSONCompareMode.NON_EXTENSIBLE);
    }

    private static String buildUrlEquipments(String equipments, String variantId) {
        StringBuffer url = new StringBuffer("/v1/networks/{networkUuid}/voltage-levels/{voltageLevelId}/");
        url.append(equipments);
        if (variantId != null) {
            url.append("?variantId=" + variantId);
        }
        return url.toString();
    }

    private void succeedingTestForCountries(UUID networkUuid, String variantId, String expectedJson) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        MvcResult mvcResult = mvc.perform(get("/v1/networks/{networkUuid}/countries", networkUuid).queryParams(queryParams))
                .andExpect(status().isOk())
                .andReturn();

        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.STRICT_ORDER);
    }

    private void succeedingTestForNominalVoltages(UUID networkUuid, String variantId, String expectedJson) throws Exception {
        LinkedMultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add(QUERY_PARAM_VARIANT_ID, variantId);
        MvcResult mvcResult = mvc.perform(get("/v1/networks/{networkUuid}/nominal-voltages", networkUuid).queryParams(queryParams))
                .andExpect(status().isOk())
                .andReturn();

        JSONAssert.assertEquals(expectedJson, mvcResult.getResponse().getContentAsString(), JSONCompareMode.STRICT_ORDER);
    }

    private void succeedingTestForGetSubstationIdForVoltageLevel(UUID networkUuid, String voltageLevelId, String variantId, String expectedJson) throws Exception {
        StringBuffer url = new StringBuffer("/v1/networks/{networkUuid}/voltage-levels/{voltageLevelId}/substation-id");
        if (variantId != null) {
            url.append("?variantId=" + variantId);
        }

        MvcResult res = mvc.perform(get(url.toString(), networkUuid, voltageLevelId))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();
        assertEquals(res.getResponse().getContentAsString(), expectedJson);
    }

    private void returningNullTestForGetSubstationIdForVoltageLevel(UUID networkUuid, String voltageLevelId, String variantId, String expectedJson) throws Exception {
        StringBuffer url = new StringBuffer("/v1/networks/{networkUuid}/voltage-levels/{voltageLevelId}/substation-id");
        if (variantId != null) {
            url.append("?variantId=" + variantId);
        }

        MvcResult res = mvc.perform(get(url.toString(), networkUuid, voltageLevelId))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(res.getResponse().getContentAsString(), expectedJson);
    }

    @Test
    void shouldReturnGeneratorsInfosByIds() throws Exception {
        succeedingTestForElementsInfosByIds(NETWORK_UUID, null, ElementType.GENERATOR, InfoType.TAB,
                List.of("GEN", "GEN2"), resourceToString("/generators-tab-data.json"));
        succeedingTestForElementsInfosByIds(NETWORK_UUID, VARIANT_ID, ElementType.GENERATOR, InfoType.TAB,
                List.of("GEN", "GEN2"), resourceToString("/generators-tab-data.json"));
    }

    @Test
    void shouldReturnBatteriesInfosByIds() throws Exception {
        succeedingTestForElementsInfosByIds(NETWORK_UUID, null, ElementType.BATTERY, InfoType.TAB,
                List.of("BATTERY1", "BATTERY2"), resourceToString("/batteries-tab-data.json"));
        succeedingTestForElementsInfosByIds(NETWORK_UUID, VARIANT_ID, ElementType.BATTERY, InfoType.TAB,
                List.of("BATTERY1", "BATTERY2"), resourceToString("/batteries-tab-data.json"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfElementsInfosByIdsForInvalidNetwork() throws Exception {
        notFoundTestForElementsInfosByIds(NOT_FOUND_NETWORK_ID, null, ElementType.GENERATOR, InfoType.FORM,
                List.of("GEN"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfElementsInfosByIdsForInvalidVariant() throws Exception {
        notFoundTestForElementsInfosByIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.GENERATOR, InfoType.FORM,
                List.of("GEN"));
    }

    @Test
    void shouldReturnSubstationsTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.TAB, null, resourceToString("/substations-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.TAB, null, resourceToString("/substations-tab-data.json"));
    }

    @Test
    void shouldReturnSubstationsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("P0", "P1", "P2", "P3", "P4", "P5", "P6").toString(), ElementType.SUBSTATION, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("P1", "P2", "P3", "P4", "P5", "P6").toString(), ElementType.SUBSTATION, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("P1", "P2").toString(), ElementType.SUBSTATION, null, List.of(150.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("P0", "P1", "P2", "P3", "P4", "P5", "P6").toString(), ElementType.SUBSTATION, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("P1", "P2", "P3", "P4", "P5", "P6").toString(), ElementType.SUBSTATION, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("P1", "P2").toString(), ElementType.SUBSTATION, null, List.of(150.0, 225.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfSubstationsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.SUBSTATION, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.SUBSTATION, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.SUBSTATION, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.SUBSTATION, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnSubstationMapData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.MAP, "P4", resourceToString("/substation-map-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.MAP, "P4", resourceToString("/substation-map-data.json"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfSubstationMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.LIST, "NOT_EXISTING_SUBSTATION");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.LIST, "NOT_EXISTING_SUBSTATION");
    }

    @Test
    void shouldReturnLinesFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.FORM, null, resourceToString("/lines-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.FORM, null, resourceToString("/lines-form-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.FORM, List.of("P3"), resourceToString("/partial-lines-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.FORM, List.of("P3"), resourceToString("/partial-lines-form-data.json"));
    }

    @Test
    void shouldReturnLinesListData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.LIST, null, resourceToString("/lines-list-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.LIST, null, resourceToString("/lines-list-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.LIST, List.of("P3"), resourceToString("/partial-lines-list-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.LIST, List.of("P3"), resourceToString("/partial-lines-list-data.json"));
    }

    @Test
    void shouldReturnLinesOperatingStatusData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.OPERATING_STATUS, null, resourceToString("/lines-operating-status-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.OPERATING_STATUS, null, resourceToString("/lines-operating-status-data.json"));
    }

    @Test
    void shouldReturnLinesIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("NHV1_NHV2_1", "NHV1_NHV2_2", "LINE3", "LINE4", "LINE7").toString(), ElementType.LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("NHV1_NHV2_1", "NHV1_NHV2_2", "LINE3", "LINE4", "LINE7").toString(), ElementType.LINE, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NHV1_NHV2_1", "NHV1_NHV2_2", "LINE3", "LINE4", "LINE7").toString(), ElementType.LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NHV1_NHV2_1", "NHV1_NHV2_2", "LINE3", "LINE4", "LINE7").toString(), ElementType.LINE, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NHV1_NHV2_1", "NHV1_NHV2_2", "LINE3").toString(), ElementType.LINE, List.of("P1"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NHV1_NHV2_1", "NHV1_NHV2_2", "LINE3").toString(), ElementType.LINE, List.of("P1"), List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of().toString(), ElementType.LINE, List.of("P1"), List.of(225.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfLinesMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LINE, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LINE, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LINE, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LINE, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfLinesIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.LINE, List.of(), null);
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.LINE, List.of(), List.of(24.0, 380.0));
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LINE, List.of(), null);
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LINE, List.of(), List.of(24.0, 380.0));
    }

    @Test
    void shouldReturnLineFormData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.LINE, InfoType.FORM, "NHV1_NHV2_1", resourceToString("/line-form-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.FORM, "NHV1_NHV2_1", resourceToString("/line-form-data.json"));
    }

    @Test
    void shouldReturnLineTooltipData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.LINE, InfoType.TOOLTIP, "NHV1_NHV2_1", resourceToString("/line-tooltip-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.TOOLTIP, "NHV1_NHV2_1", resourceToString("/line-tooltip-data.json"));

        succeedingTestForElementInfosInDc(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.TOOLTIP, "LINE3", 0.80, resourceToString("/line-tooltip-data-dc.json"));
    }

    @Test
    void shouldReturnHvdcLineMapData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.HVDC_LINE, InfoType.MAP, "HVDC1", resourceToString("/hvdc-line-map-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE, InfoType.MAP, "HVDC1", resourceToString("/hvdc-line-map-data.json"));
    }

    @Test
    void shouldReturnTieLineMapData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.TIE_LINE, InfoType.MAP, "TL1", resourceToString("/tie-line-map-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.TIE_LINE, InfoType.MAP, "TL1", resourceToString("/tie-line-map-data.json"));
    }

    @Test
    void shouldReturnNotFoundinsteadOfLineMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.LIST, "NOT_EXISTING_LINE");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.LIST, "NOT_EXISTING_LINE");
    }

    @Test
    void shouldReturnGeneratorsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of().toString(), ElementType.GENERATOR, List.of("P1"), List.of(240.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("GEN", "GEN2").toString(), ElementType.GENERATOR, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("GEN", "GEN2").toString(), ElementType.GENERATOR, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("GEN", "GEN2").toString(), ElementType.GENERATOR, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("GEN", "GEN2").toString(), ElementType.GENERATOR, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("GEN", "GEN2").toString(), ElementType.GENERATOR, List.of("P1"), null);
    }

    @Test
    void shouldReturnNotFoundInsteadOfGeneratorsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.GENERATOR, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.GENERATOR, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.GENERATOR, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.GENERATOR, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfGeneratorsIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.GENERATOR, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.GENERATOR, List.of(), List.of());
    }

    @Test
    void shouldReturnNotFoundInsteadOfGeneratorMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.GENERATOR, InfoType.LIST, "NOT_EXISTING_GEN");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.GENERATOR, InfoType.LIST, "NOT_EXISTING_GEN");
    }

    @Test
    void shouldReturnTwoWindingsTransformersIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("NGEN_NHV1", "NGEN_NHV2", "NHV2_NLOAD").toString(), ElementType.TWO_WINDINGS_TRANSFORMER, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("NGEN_NHV1", "NGEN_NHV2", "NHV2_NLOAD").toString(), ElementType.TWO_WINDINGS_TRANSFORMER, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NGEN_NHV1", "NGEN_NHV2", "NHV2_NLOAD").toString(), ElementType.TWO_WINDINGS_TRANSFORMER, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NGEN_NHV1", "NGEN_NHV2", "NHV2_NLOAD").toString(), ElementType.TWO_WINDINGS_TRANSFORMER, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NGEN_NHV1", "NGEN_NHV2").toString(), ElementType.TWO_WINDINGS_TRANSFORMER, List.of("P1"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("NGEN_NHV1", "NGEN_NHV2").toString(), ElementType.TWO_WINDINGS_TRANSFORMER, List.of("P1"), List.of(24.0, 380.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfTwoWindingsTransformersMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfTwoWindingsTransformersIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.TWO_WINDINGS_TRANSFORMER, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.TWO_WINDINGS_TRANSFORMER, List.of(), List.of());
    }

    @Test
    void shouldReturnNotFoundInsteadOfTwoWindingsTransformerMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.LIST, "NOT_EXISTING_2WT");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.LIST, "NOT_EXISTING_2WT");
    }

    @Test
    void shouldReturnThreeWindingsTransformersIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("TWT", "TWT21", "TWT32").toString(), ElementType.THREE_WINDINGS_TRANSFORMER, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("TWT", "TWT21", "TWT32").toString(), ElementType.THREE_WINDINGS_TRANSFORMER, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of().toString(), ElementType.THREE_WINDINGS_TRANSFORMER, null, List.of(75.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("TWT", "TWT21", "TWT32").toString(), ElementType.THREE_WINDINGS_TRANSFORMER, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("TWT", "TWT21", "TWT32").toString(), ElementType.THREE_WINDINGS_TRANSFORMER, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of().toString(), ElementType.THREE_WINDINGS_TRANSFORMER, null, List.of(75.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("TWT", "TWT21", "TWT32").toString(), ElementType.THREE_WINDINGS_TRANSFORMER, null, List.of(225.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfThreeWindingsTransformersMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfThreeWindingsTransformersIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.THREE_WINDINGS_TRANSFORMER, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.THREE_WINDINGS_TRANSFORMER, List.of(), List.of());
    }

    @Test
    void shouldReturnAllData() throws Exception {
        succeedingTestForAllEquipmentsInfos(NETWORK_UUID, null, null, resourceToString("/all-data.json"));
        succeedingTestForAllEquipmentsInfos(NETWORK_UUID, null, List.of("P3"), resourceToString("/partial-all-data.json"));
        succeedingTestForAllEquipmentsInfos(NETWORK_UUID, VARIANT_ID, null, resourceToString("/all-data-in-variant.json"));
        succeedingTestForAllEquipmentsInfos(NETWORK_UUID, VARIANT_ID, List.of("P3"), resourceToString("/partial-all-data-in-variant.json"));
        succeedingTestForAllEquipmentsInfos(NETWORK_UUID, null, List.of("P3", "P6"), resourceToString("/partial-all-map-data-no-redundant-lines.json"));
    }

    @Test
    void shouldReturnAllDataWithoutOptionals() throws Exception {
        succeedingTestForAllEquipmentsInfos(NETWORK_UUID, null, null, resourceToString("/all-data-without-optionals.json"), false);
    }

    @Test
    void shouldReturnNotFoundInsteadOfAllData() throws Exception {
        notFoundTestForAllEquipmentsInfos(NOT_FOUND_NETWORK_ID, null, List.of());
        notFoundTestForAllEquipmentsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, List.of());
        notFoundTestForAllEquipmentsInfos(NOT_FOUND_NETWORK_ID, null, List.of("P1"));
        notFoundTestForAllEquipmentsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, List.of("P1"));
    }

    @Test
    void shouldReturnBatteriesIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("BATTERY1", "BATTERY2").toString(), ElementType.BATTERY, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("BATTERY1", "BATTERY2").toString(), ElementType.BATTERY, null, List.of(24.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("BATTERY2").toString(), ElementType.BATTERY, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BATTERY1", "BATTERY2").toString(), ElementType.BATTERY, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BATTERY1", "BATTERY2").toString(), ElementType.BATTERY, null, List.of(24.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BATTERY2").toString(), ElementType.BATTERY, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BATTERY1").toString(), ElementType.BATTERY, List.of("P1"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BATTERY1").toString(), ElementType.BATTERY, List.of("P1"), List.of(225.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfBatteriesMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.BATTERY, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.BATTERY, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.BATTERY, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.BATTERY, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfBatteriesIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.BATTERY, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.BATTERY, List.of(), List.of());
    }

    @Test
    void shouldReturnNotFoundInsteadOfBatteryMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.BATTERY, InfoType.LIST, "NOT_EXISTING_BAT");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.BATTERY, InfoType.LIST, "NOT_EXISTING_BAT");
    }

    @Test
    void shouldReturnBatteriesFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BATTERY, InfoType.FORM, List.of("P1", "P3"), resourceToString("/batteries-map-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BATTERY, InfoType.FORM, List.of("P1", "P3"), resourceToString("/batteries-map-data.json"), List.of());
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BATTERY, InfoType.FORM, List.of("P1", "P3"), resourceToString("/batteries-map-data.json"));
    }

    @Test
    void shouldReturnBatteriesTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BATTERY, InfoType.TAB, null, resourceToString("/batteries-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BATTERY, InfoType.TAB, null, resourceToString("/batteries-tab-data.json"));
    }

    @Test
    void shouldReturnBoundaryIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("BL1", "BL2").toString(), ElementType.BOUNDARY_LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("BL1", "BL2").toString(), ElementType.BOUNDARY_LINE, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BL1", "BL2").toString(), ElementType.BOUNDARY_LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BL1", "BL2").toString(), ElementType.BOUNDARY_LINE, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BL1", "BL2").toString(), ElementType.BOUNDARY_LINE, List.of("P1", "P3"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("BL1", "BL2").toString(), ElementType.BOUNDARY_LINE, List.of("P1", "P3"), List.of(24.0, 380.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfBoundaryLinesMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.BOUNDARY_LINE, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.BOUNDARY_LINE, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.BOUNDARY_LINE, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.BOUNDARY_LINE, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfBoundaryLinesIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.BOUNDARY_LINE, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.BOUNDARY_LINE, List.of(), List.of());
    }

    @Test
    void shouldReturnLoadsFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LOAD, InfoType.FORM, null, resourceToString("/loads-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LOAD, InfoType.FORM, null, resourceToString("/loads-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LOAD, InfoType.FORM, List.of("P2"), resourceToString("/partial-loads-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LOAD, InfoType.FORM, List.of("P2"), resourceToString("/partial-loads-form-data.json"));
    }

    @Test
    void shouldReturnBusBarSectionFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BUSBAR_SECTION, InfoType.FORM, null, resourceToString("/bus-bar-section-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BUSBAR_SECTION, InfoType.FORM, null, resourceToString("/bus-bar-section-form-data.json"));
    }

    @Test
    void shouldReturnBusBarSectionListData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BUSBAR_SECTION, InfoType.LIST, null, resourceToString("/bus-bar-section-list-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BUSBAR_SECTION, InfoType.LIST, null, resourceToString("/bus-bar-section-list-data.json"));
    }

    @Test
    void shouldReturnBusBarSectionOperatingStatusData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BUSBAR_SECTION, InfoType.OPERATING_STATUS, null, resourceToString("/bus-bar-section-operating-status-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BUSBAR_SECTION, InfoType.OPERATING_STATUS, null, resourceToString("/bus-bar-section-operating-status-data.json"));
    }

    @Test
    void shouldReturnLoadsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("LOAD", "LOAD_WITH_NULL_NAME", "LOAD_ID").toString(), ElementType.LOAD, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of().toString(), ElementType.LOAD, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("LOAD", "LOAD_WITH_NULL_NAME", "LOAD_ID").toString(), ElementType.LOAD, null, List.of(150.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LOAD", "LOAD_WITH_NULL_NAME", "LOAD_ID").toString(), ElementType.LOAD, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of().toString(), ElementType.LOAD, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LOAD", "LOAD_WITH_NULL_NAME", "LOAD_ID").toString(), ElementType.LOAD, null, List.of(150.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LOAD", "LOAD_WITH_NULL_NAME", "LOAD_ID").toString(), ElementType.LOAD, List.of("P1", "P2"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LOAD", "LOAD_WITH_NULL_NAME", "LOAD_ID").toString(), ElementType.LOAD, List.of("P1", "P2"), List.of(150.0, 225.0, 380.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfLoadsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LOAD, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LOAD, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LOAD, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LOAD, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfLoadsIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.LOAD, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LOAD, List.of(), List.of());
    }

    @Test
    void shouldReturnLoadFormData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.LOAD, InfoType.FORM, "LOAD", resourceToString("/load-form-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.LOAD, InfoType.FORM, "LOAD", resourceToString("/load-form-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.LOAD, InfoType.FORM, "LOAD_WITH_NULL_NAME", resourceToString("/load-form-data-test-null-name.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.LOAD, InfoType.FORM, "LOAD_ID", resourceToString("/load-form-data-not-null-name.json"));
    }

    @Test
    void shouldReturnLoadTooltipData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.LOAD, InfoType.TOOLTIP, "LOAD", resourceToString("/load-tooltip-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.LOAD, InfoType.TOOLTIP, "LOAD", resourceToString("/load-tooltip-data.json"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfLoadMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.LOAD, InfoType.LIST, "LOAD2ef");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.LOAD, InfoType.LIST, "LOAD2dqs");
    }

    @Test
    void shouldReturnShuntCompensatorsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("SHUNT1", "SHUNT2", "SHUNT_VLNB", "SHUNT_NON_LINEAR").toString(), ElementType.SHUNT_COMPENSATOR, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("SHUNT1", "SHUNT2", "SHUNT_VLNB", "SHUNT_NON_LINEAR").toString(), ElementType.SHUNT_COMPENSATOR, null, List.of(24.0, 225.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("SHUNT2", "SHUNT_VLNB", "SHUNT_NON_LINEAR").toString(), ElementType.SHUNT_COMPENSATOR, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SHUNT1", "SHUNT2", "SHUNT3", "SHUNT_VLNB", "SHUNT_NON_LINEAR").toString(), ElementType.SHUNT_COMPENSATOR, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SHUNT2", "SHUNT3", "SHUNT_VLNB", "SHUNT_NON_LINEAR").toString(), ElementType.SHUNT_COMPENSATOR, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SHUNT1", "SHUNT2", "SHUNT3").toString(), ElementType.SHUNT_COMPENSATOR, List.of("P1", "P2", "P3"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SHUNT1", "SHUNT2", "SHUNT3").toString(), ElementType.SHUNT_COMPENSATOR, List.of("P1", "P2", "P3"), List.of(24.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SHUNT1").toString(), ElementType.SHUNT_COMPENSATOR, List.of("P1", "P2", "P3"), List.of(225.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfShuntCompensatorsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.SHUNT_COMPENSATOR, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.SHUNT_COMPENSATOR, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.SHUNT_COMPENSATOR, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.SHUNT_COMPENSATOR, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfShuntCompensatorsIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.SHUNT_COMPENSATOR, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.SHUNT_COMPENSATOR, List.of(), List.of());
    }

    @Test
    void shouldReturnNotFoundInsteadOfShuntCompensatorMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.SHUNT_COMPENSATOR, InfoType.LIST, "NOT_EXISTING_SC");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.SHUNT_COMPENSATOR, InfoType.LIST, "NOT_EXISTING_SC");
    }

    @Test
    void shouldReturnStaticVarCompensatorsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("SVC1", "SVC2").toString(), ElementType.STATIC_VAR_COMPENSATOR, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("SVC1").toString(), ElementType.STATIC_VAR_COMPENSATOR, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("SVC1", "SVC2").toString(), ElementType.STATIC_VAR_COMPENSATOR, null, List.of(24.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SVC1", "SVC2").toString(), ElementType.STATIC_VAR_COMPENSATOR, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SVC1").toString(), ElementType.STATIC_VAR_COMPENSATOR, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("SVC1", "SVC2").toString(), ElementType.STATIC_VAR_COMPENSATOR, null, List.of(24.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SVC1", "SVC2").toString(), ElementType.STATIC_VAR_COMPENSATOR, List.of("P1", "P2"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("SVC1", "SVC2").toString(), ElementType.STATIC_VAR_COMPENSATOR, List.of("P1", "P2"), List.of(24.0, 225.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfStaticVarCompensatorsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.STATIC_VAR_COMPENSATOR, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.STATIC_VAR_COMPENSATOR, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.STATIC_VAR_COMPENSATOR, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.STATIC_VAR_COMPENSATOR, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfStaticVarCompensatorsIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.STATIC_VAR_COMPENSATOR, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.STATIC_VAR_COMPENSATOR, List.of(), List.of());
    }

    @Test
    void shouldReturnLccConverterStationsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("LCC1", "LCC2").toString(), ElementType.LCC_CONVERTER_STATION, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("LCC1").toString(), ElementType.LCC_CONVERTER_STATION, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("LCC1", "LCC2").toString(), ElementType.LCC_CONVERTER_STATION, null, List.of(24.0, 225.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LCC1", "LCC2").toString(), ElementType.LCC_CONVERTER_STATION, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LCC1").toString(), ElementType.LCC_CONVERTER_STATION, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LCC1", "LCC2").toString(), ElementType.LCC_CONVERTER_STATION, List.of("P1", "P2"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("LCC1", "LCC2").toString(), ElementType.LCC_CONVERTER_STATION, List.of("P1", "P2"), List.of(24.0, 225.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfLccConverterStationsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LCC_CONVERTER_STATION, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LCC_CONVERTER_STATION, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LCC_CONVERTER_STATION, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LCC_CONVERTER_STATION, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfLccConverterStationsIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.LCC_CONVERTER_STATION, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LCC_CONVERTER_STATION, List.of(), List.of());
    }

    @Test
    void shouldReturnVscConverterStationsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("VSC1", "VSC3", "VSC4", "VSC5", "VSC6", "VSC2").toString(), ElementType.VSC_CONVERTER_STATION, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("VSC1", "VSC3", "VSC4", "VSC5", "VSC6", "VSC2").toString(), ElementType.VSC_CONVERTER_STATION, null, List.of(24.0, 150.0, 225.0,
                380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VSC1", "VSC3", "VSC4", "VSC5", "VSC6", "VSC2").toString(), ElementType.VSC_CONVERTER_STATION, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VSC1", "VSC3", "VSC4", "VSC5", "VSC6", "VSC2").toString(), ElementType.VSC_CONVERTER_STATION, null, List.of(24.0, 150.0, 225.0,
                380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VSC6", "VSC1", "VSC3", "VSC4", "VSC5").toString(), ElementType.VSC_CONVERTER_STATION, List.of("P1", "P2"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VSC6", "VSC1", "VSC3", "VSC4", "VSC5").toString(), ElementType.VSC_CONVERTER_STATION, List.of("P1", "P2"), List.of(24.0, 150.0,
                225.0, 380.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfVscConverterStationsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.VSC_CONVERTER_STATION, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.VSC_CONVERTER_STATION, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.VSC_CONVERTER_STATION, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.VSC_CONVERTER_STATION, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfVscConverterStationsIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.VSC_CONVERTER_STATION, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.VSC_CONVERTER_STATION, List.of(), List.of());
    }

    @Test
    void shouldReturnHvdcLinesTabData() throws Exception {
        network.getHvdcLine("HVDC1").getConverterStation1().getTerminal().getBusView().getBus().setV(27.);
        network.getHvdcLine("HVDC1").getConverterStation2().getTerminal().getBusView().getBus().setV(27.); // to get a calculated i1/i2
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE, InfoType.TAB, null, resourceToString("/hvdc-lines-tab-data.json"));
        // Rq: calculated i1/i2 not present in VARIANT_ID
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE, InfoType.TAB, null, resourceToString("/hvdc-lines-variant-tab-data.json"));
    }

    @Test
    void shouldReturnHvdcLinesLccFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE_LCC, InfoType.FORM, null, resourceToString("/hvdc-lines-lcc-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE_LCC, InfoType.FORM, null, resourceToString("/hvdc-lines-lcc-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE_LCC, InfoType.FORM, List.of("P1", "P2"), resourceToString("/partial-hvdc-line-lcc-form-data.json"));
    }

    @Test
    void shouldReturnHvdcLinesVscFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE_VSC, InfoType.FORM, null, resourceToString("/hvdc-lines-vsc-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE_VSC, InfoType.FORM, null, resourceToString("/hvdc-lines-vsc-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE_VSC, InfoType.FORM, List.of("P3"), resourceToString("/partial-hvdc-line-vsc-form-data.json"));
    }

    @Test
    void shouldReturnHvdcLinesIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("HVDC1", "HVDC3", "HVDC4", "HVDC2", "HVDC5").toString(), ElementType.HVDC_LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("HVDC1", "HVDC5").toString(), ElementType.HVDC_LINE, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1", "HVDC4", "HVDC5", "HVDC3").toString(), ElementType.HVDC_LINE, null, List.of(24.0, 150.0, 225.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1", "HVDC3", "HVDC4", "HVDC2", "HVDC5").toString(), ElementType.HVDC_LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1", "HVDC5").toString(), ElementType.HVDC_LINE, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC4", "HVDC5", "HVDC3", "HVDC1").toString(), ElementType.HVDC_LINE, List.of("P1", "P3", "P4"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC4", "HVDC5", "HVDC3", "HVDC1").toString(), ElementType.HVDC_LINE, List.of("P1", "P3", "P4"), List.of(24.0, 150.0, 225.0,
                380.0));
    }

    @Test
    void shouldReturnHvdcLinesLccIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("HVDC1", "HVDC2").toString(), ElementType.HVDC_LINE_LCC, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("HVDC1").toString(), ElementType.HVDC_LINE_LCC, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1").toString(), ElementType.HVDC_LINE_LCC, null, List.of(24.0, 150.0, 225.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1", "HVDC2").toString(), ElementType.HVDC_LINE_LCC, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1").toString(), ElementType.HVDC_LINE_LCC, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1").toString(), ElementType.HVDC_LINE_LCC, List.of("P1", "P3", "P4"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC1").toString(), ElementType.HVDC_LINE_LCC, List.of("P1", "P3", "P4"), List.of(24.0, 150.0, 225.0, 380.0));
    }

    @Test
    void shouldReturnHvdcLinesVscIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("HVDC3", "HVDC4", "HVDC5").toString(), ElementType.HVDC_LINE_VSC, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("HVDC5").toString(), ElementType.HVDC_LINE_VSC, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC3", "HVDC4", "HVDC5").toString(), ElementType.HVDC_LINE_VSC, null, List.of(24.0, 150.0, 225.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC3", "HVDC4", "HVDC5").toString(), ElementType.HVDC_LINE_VSC, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC5").toString(), ElementType.HVDC_LINE_VSC, null, List.of(24.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC3", "HVDC4", "HVDC5").toString(), ElementType.HVDC_LINE_VSC, List.of("P1", "P3", "P4"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("HVDC3", "HVDC4", "HVDC5").toString(), ElementType.HVDC_LINE_VSC, List.of("P1", "P3", "P4"), List.of(24.0, 150.0, 225.0, 380.0));
    }

    @Test
    void shouldReturnTieLinesIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("TL1").toString(), ElementType.TIE_LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("TL1").toString(), ElementType.TIE_LINE, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("TL1").toString(), ElementType.TIE_LINE, List.of("P1", "P3", "P4"), null);
    }

    @Test
    void shouldReturnNotFoundInsteadOfHvdcLinesMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.HVDC_LINE, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.HVDC_LINE, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.HVDC_LINE, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.HVDC_LINE, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfHvdcLinesIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.HVDC_LINE, List.of(), null);
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.HVDC_LINE, List.of(), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.HVDC_LINE, List.of(), null);
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.HVDC_LINE, List.of(), List.of());
    }

    @Test
    void shouldReturnNotFoundInsteadOfTieLinesIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.TIE_LINE, List.of("TL1"), null);
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.TIE_LINE, List.of("TL1"), List.of());
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.TIE_LINE, List.of(), null);
        notFoundTestForElementsIds(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.TIE_LINE, List.of(), List.of());
    }

    @Test
    void shouldReturnVoltageLevelsFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.FORM, null, resourceToString("/voltage-levels-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.FORM, null, resourceToString("/voltage-levels-form-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.FORM, List.of("P3"), resourceToString("/partial-voltage-levels-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.FORM, List.of("P3"), resourceToString("/partial-voltage-levels-form-data.json"));
    }

    @Test
    void shouldReturnVoltageLevelsListData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.LIST, null, resourceToString("/voltage-levels-list-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.LIST, null, resourceToString("/voltage-levels-list-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.LIST, List.of("P3"), resourceToString("/partial-voltage-levels-list-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.LIST, List.of("P3"), resourceToString("/partial-voltage-levels-list-data.json"));
    }

    @Test
    void shouldReturnVotlageLevelsMapData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.MAP, null, resourceToString("/voltage-levels-map-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.MAP, null, resourceToString("/voltage-levels-map-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.MAP, List.of("P3"), resourceToString("/partial-voltage-levels-map-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.MAP, List.of("P3"), resourceToString("/partial-voltage-levels-map-data.json"));
    }

    @Test
    void shouldReturnVoltageLevelTooltipData() throws Exception {
        /* network creation */
        String voltageLevelId = "VLGEN";
        Network networkWithLF = EurostagTutorialExample1Factory.createWithLFResults();
        UUID networkWithLFUuid = UUID.randomUUID();
        VoltageLevel vl = networkWithLF.getVoltageLevel(voltageLevelId);

        vl.setLowVoltageLimit(200.0);
        vl.setHighVoltageLimit(220.0);
        vl.newLoad()
                .setId("TEST_LOAD")
                .setBus("NLOAD")
                .setConnectableBus("NLOAD")
                .setP0(600.0)
                .setQ0(200.0)
                .add();

        networkWithLF.getLoad("TEST_LOAD").getTerminal()
            .setP(300.0)
            .setQ(100.0);

        networkWithLF.getVariantManager().cloneVariant(VariantManagerConstants.INITIAL_VARIANT_ID, VARIANT_ID);
        networkWithLF.getVariantManager().setWorkingVariant(VARIANT_ID);
        given(networkStoreService.getNetwork(networkWithLFUuid, PreloadingStrategy.NONE)).willReturn(networkWithLF);

        /* run tests */
        succeedingTestForElementInfosWithElementId(networkWithLFUuid, null, ElementType.VOLTAGE_LEVEL, InfoType.TOOLTIP, voltageLevelId, resourceToString("/voltage-level-tooltip-data.json"));
        succeedingTestForElementInfosWithElementId(networkWithLFUuid, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.TOOLTIP, voltageLevelId, resourceToString("/voltage-level-tooltip-data.json"));

        succeedingTestForElementInfosWithElementIdAndIccByBusId(networkWithLFUuid, null, ElementType.VOLTAGE_LEVEL, InfoType.TOOLTIP, voltageLevelId, Map.of("VLGEN_0", 10.0, "VLGEN_1", 20.0),
                resourceToString("/voltage-level-tooltip-with-icc-data.json"));
        succeedingTestForElementInfosWithElementIdAndIccByBusId(networkWithLFUuid, null, ElementType.VOLTAGE_LEVEL, InfoType.TOOLTIP, voltageLevelId, Map.of("VLGEN_0", 10.0, "VLGEN_1", 20.0),
                resourceToString("/voltage-level-tooltip-with-icc-data.json"));
    }

    @Test
    void shouldReturnVoltageLevelsIds() throws Exception {
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("VL", "VLGEN", "VLHV1", "VLHV2", "VLLOAD", "VLNEW2", "VLGEN3", "VLGEN4", "VLGEN5", "VLGEN6", "VLGEN7").toString(),
                ElementType.VOLTAGE_LEVEL, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, null, List.of("VL", "VLGEN", "VLHV1", "VLHV2", "VLLOAD", "VLNEW2", "VLGEN3", "VLGEN4", "VLGEN5", "VLGEN6", "VLGEN7").toString(),
                ElementType.VOLTAGE_LEVEL, null, List.of(24.0, 150.0, 225.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VL", "VLGEN", "VLHV1", "VLHV2", "VLLOAD", "VLNEW2", "VLGEN3", "VLGEN4", "VLGEN5", "VLGEN6", "VLGEN7").toString(),
                ElementType.VOLTAGE_LEVEL, null, null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VL", "VLGEN", "VLHV1", "VLHV2", "VLLOAD", "VLNEW2", "VLGEN3", "VLGEN4", "VLGEN5", "VLGEN6", "VLGEN7").toString(),
                ElementType.VOLTAGE_LEVEL, null, List.of(24.0, 150.0, 225.0, 380.0));
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VLGEN", "VLHV1", "VLHV2", "VLLOAD", "VLNEW2", "VLGEN3", "VLGEN4", "VLGEN5", "VLGEN6", "VLGEN7").toString(),
                ElementType.VOLTAGE_LEVEL, List.of("P1", "P2", "P3", "P4", "P5", "P6"), null);
        succeedingTestForElementsIds(NETWORK_UUID, VARIANT_ID, List.of("VLGEN", "VLHV1", "VLHV2", "VLLOAD", "VLNEW2", "VLGEN3", "VLGEN4", "VLGEN5", "VLGEN6", "VLGEN7").toString(),
                ElementType.VOLTAGE_LEVEL, List.of("P1", "P2", "P3", "P4", "P5", "P6"), List.of(24.0, 150.0, 225.0, 380.0));
    }

    @Test
    void shouldReturnNotFoundInsteadOfVoltageLevelsIds() throws Exception {
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, null, ElementType.TIE_LINE, List.of(), List.of());
        notFoundTestForElementsIds(NOT_FOUND_NETWORK_ID, VARIANT_ID_NOT_FOUND, ElementType.TIE_LINE, List.of(), List.of());
    }

    @Test
    void shouldReturnNotFoundInsteadOfVoltageLevelsMapData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.VOLTAGE_LEVEL, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.VOLTAGE_LEVEL, InfoType.LIST, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.VOLTAGE_LEVEL, InfoType.LIST, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.VOLTAGE_LEVEL, InfoType.LIST, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnVoltageLevelFormData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.FORM, "VLGEN4", resourceToString("/voltage-level-form-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.FORM, "VLGEN4", resourceToString("/voltage-level-form-data.json"));
    }

    @Test
    void shouldReturnVoltageLevelBusbarSectionsFormInfos() throws Exception {
        succeedingTestGettingBusBarSectionsInfos(NETWORK_UUID, null, "VLGEN4", resourceToString("/busbar-sections-all-data.json"));
    }

    @Test
    void shouldReturnVoltageLevelFeederBaysFormInfos() throws Exception {
        succeedingTestGettingFeederBaysInfos(NETWORK_UUID, null, "VLGEN4", resourceToString("/feeder-bays-data.json"));
    }

    @Test
    void shouldReturnVoltageLevelSwitchesFormInfos() throws Exception {
        succeedingTestGettingSwitchesInfos(NETWORK_UUID, null, "VLGEN4", resourceToString("/switches-data.json"));
        succeedingTestGettingSwitchesInfos(NETWORK_UUID, VARIANT_ID, "VLGEN4", resourceToString("/switches-data-in-variant.json"));
    }

    @Test
    void shouldReturnVoltageLevelNonSymmetricalBusbarsFormData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.FORM, "VLGEN5", resourceToString("/voltage-level-non-symmetrical-busbars-form-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.FORM, "VLGEN5",
                resourceToString("/voltage-level-non-symmetrical-busbars-form-data.json"));
    }

    @Test
    void shouldReturnVotlageLevelTabData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.TAB, "VLGEN4", resourceToString("/voltage-level-tab-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.TAB, "VLGEN4", resourceToString("/voltage-level-tab-data.json"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfVotlageLevelMapData() throws Exception {
        notFoundTestForElementInfos(NETWORK_UUID, null, ElementType.VOLTAGE_LEVEL, InfoType.LIST, "NOT_EXISTING_VL");
        notFoundTestForElementInfos(NETWORK_UUID, VARIANT_ID, ElementType.VOLTAGE_LEVEL, InfoType.LIST, "NOT_EXISTING_VL");
    }

    @Test
    void shouldReturnAnErrorInsteadOfBusesMapData() throws Exception {
        failingBusOrBusbarSectionTest("configured-buses", NOT_FOUND_NETWORK_ID, "VLGEN", null);
        failingBusOrBusbarSectionTest("configured-buses", NETWORK_UUID, "VLGEN", VARIANT_ID_NOT_FOUND);
    }

    @Test
    void shouldReturnBusesOrBusbarSectionsData() throws Exception {
        succeedingEquipmentsTest("buses-or-busbar-sections", NETWORK_UUID, "VLGEN4", null, resourceToString("/busbar-sections-data.json"));
        succeedingEquipmentsTest("buses-or-busbar-sections", NETWORK_UUID, "VLGEN4", VARIANT_ID, resourceToString("/busbar-sections-data.json"));
        succeedingEquipmentsTest("buses-or-busbar-sections", NETWORK_UUID, "VLGEN", null, resourceToString("/buses-data.json"));
        succeedingEquipmentsTest("buses-or-busbar-sections", NETWORK_UUID, "VLGEN", VARIANT_ID, resourceToString("/buses-data.json"));
    }

    @Test
    void shouldReturnAnErrorInsteadOfBusbarSectionMapData() throws Exception {
        failingBusOrBusbarSectionTest("busbar-sections", NOT_FOUND_NETWORK_ID, "VLGEN4", null);
        failingBusOrBusbarSectionTest("busbar-sections", NETWORK_UUID, "VLGEN4", VARIANT_ID_NOT_FOUND);
    }

    @Test
    void shouldReturnHvdcShuntCompensatorMapData() throws Exception {
        succeedingHvdcWithShuntCompensatorsTest(NETWORK_UUID, "HVDC1", null, resourceToString("/hvdc-line-with-shunt-compensators-map-data.json"));
    }

    @Test
    void shouldReturnVoltageLevelEquipments() throws Exception {
        succeedingTestForEquipmentsInfos(NETWORK_UUID, null, "voltage-levels/VLGEN/equipments", List.of(), resourceToString("/voltage-level-VLGEN-equipments.json"));
        succeedingTestForEquipmentsInfos(NETWORK_UUID, VARIANT_ID, "voltage-levels/VLGEN/equipments", List.of(), resourceToString("/voltage-level-VLGEN-equipments.json"));
    }

    @Test
    void shouldReturnSubstationsFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.FORM, null, resourceToString("/substations-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.FORM, null, resourceToString("/substations-form-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.FORM, List.of("P3"), resourceToString("/partial-substations-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.FORM, List.of("P3"), resourceToString("/partial-substations-form-data.json"));
    }

    @Test
    void shouldReturnSubstationsMapData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.MAP, null, resourceToString("/substations-map-data_without_vl.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.MAP, null, resourceToString("/substations-map-data.json"), List.of(24.0, 150.0, 225.0, 380.0, 400.0));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.MAP, List.of("P1"), resourceToString("/partial-substations-map-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.MAP, List.of("P1"), resourceToString("/partial-substations-map-data.json"));
    }

    @Test
    void shouldReturnSubstationsListData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.LIST, null, resourceToString("/substations-list-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.LIST, null, resourceToString("/substations-list-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SUBSTATION, InfoType.LIST, List.of("P1"), resourceToString("/partial-substations-list-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SUBSTATION, InfoType.LIST, List.of("P1"), resourceToString("/partial-substations-list-data.json"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfMapSubstationsData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.SUBSTATION, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.SUBSTATION, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.SUBSTATION, InfoType.MAP, List.of("P1", "P2"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.SUBSTATION, InfoType.MAP, List.of("P1", "P2"));
    }

    @Test
    void shouldReturnLinesMapData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.MAP, null, resourceToString("/lines-map-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.MAP, null, resourceToString("/lines-map-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.MAP, List.of("P1"), resourceToString("/partial-lines-map-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LINE, InfoType.MAP, List.of("P1"), resourceToString("/partial-lines-map-data.json"), List.of(24.0, 380.0, 225.0));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LINE, InfoType.MAP, List.of("P1"), resourceToString("/partial-lines-map-data.json"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfMapLinesData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LINE, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LINE, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.LINE, InfoType.MAP, List.of("P1"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.LINE, InfoType.MAP, List.of("P1"));
    }

    @Test
    void shouldReturnTieLinesMapData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.TIE_LINE, InfoType.MAP, null, "[" + resourceToString("/tie-line-map-data.json") + "]");
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.TIE_LINE, InfoType.MAP, null, "[" + resourceToString("/tie-line-map-data.json") + "]");

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.TIE_LINE, InfoType.MAP, List.of("P2"), "[]");
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.TIE_LINE, InfoType.MAP, List.of("P2"), "[]");
    }

    @Test
    void shouldReturnNotFoundInsteadOfMapTieLinesData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.TIE_LINE, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.TIE_LINE, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.TIE_LINE, InfoType.MAP, List.of("P1"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.TIE_LINE, InfoType.MAP, List.of("P1"));
    }

    @Test
    void shouldReturnHvdcLinesMapData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE, InfoType.MAP, null, resourceToString("/hvdc-lines-map-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE, InfoType.MAP, null, resourceToString("/hvdc-lines-map-data.json"));

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE, InfoType.MAP, List.of("P2"), "[]");
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE, InfoType.MAP, List.of("P2"), "[]", List.of(380.0));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE, InfoType.MAP, List.of("P2"), "[]");

        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE, InfoType.MAP, List.of("P1"), resourceToString("/partial-map-hvdc-lines-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE, InfoType.MAP, List.of("P1"), resourceToString("/partial-map-hvdc-lines-data.json"));
    }

    @Test
    void shouldReturnNotFoundInsteadOfMapHvdcLinesData() throws Exception {
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.HVDC_LINE, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.HVDC_LINE, InfoType.MAP, List.of());
        notFoundTestForElementsInfos(NOT_FOUND_NETWORK_ID, null, ElementType.HVDC_LINE, InfoType.MAP, List.of("P1"));
        notFoundTestForElementsInfos(NETWORK_UUID, VARIANT_ID_NOT_FOUND, ElementType.HVDC_LINE, InfoType.MAP, List.of("P1"));
    }

    @Test
    void shouldReturnLineVoltageLevelId() throws Exception {
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, null, "NHV1_NHV2_1", ThreeSides.ONE, "VLHV1");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, null, "NHV1_NHV2_1", ThreeSides.TWO, "VLHV2");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, "NHV1_NHV2_1", ThreeSides.ONE, "VLHV1");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, "NHV1_NHV2_1", ThreeSides.TWO, "VLHV2");
    }

    @Test
    void shouldReturn2WTVoltageLevelIdFor() throws Exception {
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, null, "NGEN_NHV1", ThreeSides.ONE, "VLGEN");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, null, "TWT", ThreeSides.TWO, "VLNEW2");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, "NGEN_NHV1", ThreeSides.ONE, "VLGEN");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, "TWT", ThreeSides.TWO, "VLNEW2");
    }

    @Test
    void shouldReturn3WTVoltageLevelId() throws Exception {
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, null, "TWT", ThreeSides.ONE, "VLHV1");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, null, "TWT", ThreeSides.TWO, "VLNEW2");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, null, "TWT", ThreeSides.THREE, "VLGEN");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, "TWT", ThreeSides.ONE, "VLHV1");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, "TWT", ThreeSides.TWO, "VLNEW2");
        succeedingTestForBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, "TWT", ThreeSides.THREE, "VLGEN");
    }

    @Test
    void shouldNotExistBranchOr3WTVoltageLevelId() throws Exception {
        shouldNotExistBranchOr3WTVoltageLevelId(NETWORK_UUID, null, ThreeSides.ONE, "NOT_EXISTING_EQUIPMENT");
        shouldNotExistBranchOr3WTVoltageLevelId(NETWORK_UUID, VARIANT_ID, ThreeSides.ONE, "NOT_EXISTING_EQUIPMENT");
    }

    @Test
    void shouldReturnTwoWindingsTransformerOperatingStatusData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.OPERATING_STATUS, null,
                resourceToString("/2-windings-transformer-operating-status-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.OPERATING_STATUS, null,
                resourceToString("/2-windings-transformer-operating-status-data.json"));
    }

    @Test
    void shouldReturnThreeWindingsTransformerOperatingStatusData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.OPERATING_STATUS, null,
                resourceToString("/3-windings-transformer-operating-status-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.OPERATING_STATUS, null,
                resourceToString("/3-windings-transformer-operating-status-data.json"));
    }

    @Test
    void shouldReturnHvdcLinesOperatingStatusData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.HVDC_LINE, InfoType.OPERATING_STATUS, null, resourceToString("/hvdc-lines-operating-status-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.HVDC_LINE, InfoType.OPERATING_STATUS, null, resourceToString("/hvdc-lines-operating-status-data.json"));
    }

    @Test
    void shouldReturnGeneratorsFormData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.GENERATOR, InfoType.FORM, "GEN", resourceToString("/generator-map-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.GENERATOR, InfoType.FORM, "GEN", resourceToString("/generator-map-data.json"));
    }

    @Test
    void shouldReturnGeneratorsTooltipData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.GENERATOR, InfoType.TOOLTIP, "GEN", resourceToString("/generator-tooltip-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.GENERATOR, InfoType.TOOLTIP, "GEN", resourceToString("/generator-tooltip-data.json"));
    }

    @Test
    void shouldReturnGeneratorsTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.GENERATOR, InfoType.TAB, null, resourceToString("/generators-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.GENERATOR, InfoType.TAB, null, resourceToString("/generators-tab-data.json"));
    }

    @Test
    void shouldReturnGeneratorsTabDataWithoutOptionals() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.GENERATOR, InfoType.TAB, null, resourceToString("/generators-tab-data-without-optionals.json"), null, false);
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.GENERATOR, InfoType.TAB, null, resourceToString("/generators-tab-data-without-optionals.json"), null, false);
    }

    @Test
    void shouldReturnBatteryTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BATTERY, InfoType.TAB, null, resourceToString("/batteries-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BATTERY, InfoType.TAB, null, resourceToString("/batteries-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BATTERY, InfoType.TAB, List.of("P1"), resourceToString("/partial-batteries-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BATTERY, InfoType.TAB, List.of("P1"), resourceToString("/partial-batteries-tab-data.json"));
    }

    @Test
    void shouldReturnShuntCompensatorTabData() throws Exception {
        network.getShuntCompensator("SHUNT_VLNB").getTerminal().getBusView().getBus().setV(3.5); // to add a loadflow computed voltage
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SHUNT_COMPENSATOR, InfoType.TAB, null, resourceToString("/shunt-compensators-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.SHUNT_COMPENSATOR, InfoType.TAB, null, resourceToString("/shunt-compensators-tab-data-in-variant.json"));
        JsonNode withoutBus = objectMapper.readTree(resourceToString("/shunt-compensators-tab-data.json"));
        withoutBus.forEach(shunt -> ((ObjectNode) shunt).remove("bus"));
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.SHUNT_COMPENSATOR, InfoType.TAB, null, withoutBus.toString(), null, false);
    }

    @Test
    void shouldReturnShuntCompensatorFormData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.SHUNT_COMPENSATOR, InfoType.FORM, "SHUNT_VLNB", resourceToString("/shunt-compensator-map-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.SHUNT_COMPENSATOR, InfoType.FORM, "SHUNT_VLNB",
                resourceToString("/shunt-compensator-map-data-in-variant.json"));
    }

    @Test
    void shouldReturnBoundaryLineTabData() throws Exception {
        network.getBoundaryLine("BL1").getTerminal().getBusView().getBus().setV(27.); // to get a calculated I
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.BOUNDARY_LINE, InfoType.TAB, null, resourceToString("/boundary-lines-tab-data.json"));
        // Rq: calculated I not present in VARIANT_ID
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.BOUNDARY_LINE, InfoType.TAB, null, resourceToString("/boundary-lines-variant-tab-data.json"));
    }

    @Test
    void shouldReturnStaticVarCompensatorTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.STATIC_VAR_COMPENSATOR, InfoType.TAB, null, resourceToString("/static-var-compensators-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.STATIC_VAR_COMPENSATOR, InfoType.TAB, null, resourceToString("/static-var-compensators-tab-data.json"));
    }

    @Test
    void shouldReturnStaticVarCompensatorFormData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.STATIC_VAR_COMPENSATOR, InfoType.FORM, null, resourceToString("/static-var-compensators-form-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.STATIC_VAR_COMPENSATOR, InfoType.FORM, null, resourceToString("/static-var-compensators-form-data.json"));
    }

    @Test
    void shouldReturnLccConverterStationTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.LCC_CONVERTER_STATION, InfoType.TAB, null, resourceToString("/lcc-converter-stations-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.LCC_CONVERTER_STATION, InfoType.TAB, null, resourceToString("/lcc-converter-stations-tab-data.json"));
    }

    @Test
    void shouldReturnVscConverterStationTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.VSC_CONVERTER_STATION, InfoType.TAB, null, resourceToString("/vsc-converter-stations-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.VSC_CONVERTER_STATION, InfoType.TAB, null, resourceToString("/vsc-converter-stations-tab-data.json"));
    }

    @Test
    void shouldReturnTwoWindingsTransformerTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TAB, null, resourceToString("/2-windings-transformers-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TAB, null, resourceToString("/2-windings-transformers-tab-data.json"));
    }

    @Test
    void shouldReturnTwoWindingsTransformerTabDataWithoutOptionals() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TAB, null, resourceToString("/2-windings-transformers-tab-data-without-optionals.json"), null,
                false);
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TAB, null, resourceToString("/2-windings-transformers-tab-data-without-optionals.json"),
                null, false);
    }

    @Test
    void shouldReturnTwoWindingsTransformerFormData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.FORM, "NGEN_NHV1", resourceToString("/2-windings-transformer-map-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.FORM, "NGEN_NHV1",
                resourceToString("/2-windings-transformer-map-data.json"));
    }

    @Test
    void shouldReturnTwoWindingsTransformerTooltipData() throws Exception {
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TOOLTIP, "NGEN_NHV1",
                resourceToString("/2-windings-transformer-tooltip-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TOOLTIP, "NGEN_NHV1",
                resourceToString("/2-windings-transformer-tooltip-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, null, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TOOLTIP, "NHV2_NLOAD",
                resourceToString("/2-windings-transformer-ratio-tooltip-data.json"));
        succeedingTestForElementInfosWithElementId(NETWORK_UUID, VARIANT_ID, ElementType.TWO_WINDINGS_TRANSFORMER, InfoType.TOOLTIP, "NHV2_NLOAD",
                resourceToString("/2-windings-transformer-ratio-tooltip-data.json"));
    }

    @Test
    void shouldReturnThreeWindingsTransformerTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.TAB, null, resourceToString("/3-windings-transformers-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.TAB, null, resourceToString("/3-windings-transformers-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.TAB, List.of("P3"), "[]");
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.THREE_WINDINGS_TRANSFORMER, InfoType.TAB, List.of("P3"), "[]");
    }

    @Test
    void shouldReturnCountries() throws Exception {
        succeedingTestForCountries(NETWORK_UUID, null, List.of("FR").toString());
        succeedingTestForCountries(NETWORK_UUID, VARIANT_ID_2, List.of("AF", "FR").toString());
    }

    @Test
    void shouldReturnSubstationIdForVoltageLevel() throws Exception {
        succeedingTestForGetSubstationIdForVoltageLevel(NETWORK_UUID, "VLGEN6", null, "P6");
        succeedingTestForGetSubstationIdForVoltageLevel(NETWORK_UUID, "VLGEN6", VARIANT_ID_2, "P6");
    }

    @Test
    void shouldReturnNullableSubstationIdForVoltageLevel() throws Exception {
        returningNullTestForGetSubstationIdForVoltageLevel(NETWORK_UUID, "VL", null, "");
        returningNullTestForGetSubstationIdForVoltageLevel(NETWORK_UUID, "VL", VARIANT_ID_2, "");
    }

    @Test
    void shouldReturnNominalVoltages() throws Exception {
        succeedingTestForNominalVoltages(NETWORK_UUID, null, List.of(380.0, 225.0, 150.0, 24.0).toString());
        succeedingTestForNominalVoltages(NETWORK_UUID, VARIANT_ID_2, List.of(400.0, 380.0, 225.0, 150.0, 24.0).toString());
    }

    @Test
    void shouldReturnBusesSectionTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_2_UUID, null, ElementType.BUS, InfoType.TAB, null, resourceToString("/buses-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_2_UUID, null, ElementType.BUS, InfoType.TAB, List.of("n9828181c-7977-4592-ba19-008976e4254e_substation1"), resourceToString("/buses-tab-data.json"));
    }

    @Test
    void shouldReturnTieLinesTabData() throws Exception {
        succeedingTestForElementsInfos(NETWORK_UUID, null, ElementType.TIE_LINE, InfoType.TAB, null, resourceToString("/tie-lines-tab-data.json"));
        succeedingTestForElementsInfos(NETWORK_UUID, VARIANT_ID, ElementType.TIE_LINE, InfoType.TAB, null, resourceToString("/tie-lines-tab-data.json"));
        succeedingTestForElementInfosInDc(NETWORK_UUID, VARIANT_ID, ElementType.TIE_LINE, InfoType.TAB, "TL1", 0.80, resourceToString("/tie-line-tab-data-dc.json"));
    }

    private void assertProblemDetailBody(String responseBody, String expectedBusinessErrorCode) throws IOException {
        JsonNode body = objectMapper.readTree(responseBody);
        assertEquals(expectedBusinessErrorCode, body.get("businessErrorCode").asText());
        Assertions.assertTrue(body.has("detail"));
        Assertions.assertFalse(body.get("detail").asText().isBlank());
        Assertions.assertTrue(body.has("server"));
        Assertions.assertFalse(body.get("server").asText().isBlank());
        Assertions.assertTrue(body.has("timestamp"));
        Assertions.assertFalse(body.get("timestamp").asText().isBlank());
    }

    @Test
    void shouldReturnNetworkNotFoundBusinessErrorCode() throws Exception {
        String res = mvc.perform(get("/v1/networks/{networkUuid}/countries", NOT_FOUND_NETWORK_ID))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertProblemDetailBody(res, "networkMap.networkNotFound");
    }

    @Test
    void shouldReturnVoltageLevelNotFoundBusinessErrorCode() throws Exception {
        String res = mvc.perform(get("/v1/networks/{networkUuid}/voltage-levels/{voltageLevelId}/buses-or-busbar-sections", NETWORK_UUID, "NOT_EXISTING_VL"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertProblemDetailBody(res, "networkMap.voltageLevelNotFound");
    }

    @Test
    void shouldReturnElementNotFoundBusinessErrorCode() throws Exception {
        String res = mvc.perform(get("/v1/networks/{networkUuid}/elements/{elementId}", NETWORK_UUID, "NOT_EXISTING_LINE")
                        .queryParam(QUERY_PARAM_ELEMENT_TYPE, ElementType.LINE.name())
                        .queryParam(QUERY_PARAM_INFO_TYPE, InfoType.LIST.name()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertProblemDetailBody(res, "networkMap.elementNotFound");
    }
}
