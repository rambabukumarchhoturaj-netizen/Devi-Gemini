package com.devi.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DeviCentralMindTest {

    @Test
    public void greetingAndTimeStayLocalWithoutConsent() {
        DeviCentralMind.Decision hello = DeviCentralMind.decideFor(
            "नमस्ते", false, false, false, false);
        assertEquals(DeviCentralMind.Route.LOCAL_RULE, hello.route);
        assertNotNull(hello.localAnswer);

        DeviCentralMind.Decision time = DeviCentralMind.decideFor(
            "time", false, false, false, false);
        assertEquals(DeviCentralMind.Route.LOCAL_RULE, time.route);
        assertTrue(time.localAnswer.contains("बजे"));
    }

    @Test
    public void sensitiveInputIsBlockedEvenWithAllConsents() {
        DeviCentralMind.Decision decision = DeviCentralMind.decideFor(
            "मेरा password क्या है", false, false, true, true);
        assertEquals(DeviCentralMind.Route.BLOCKED, decision.route);
        assertEquals(DeviCentralMind.BLOCK_SENSITIVE, decision.blockCode);
        assertEquals(null, decision.localAnswer);
    }

    @Test
    public void localModelRouteDoesNotRequireCloudConsent() {
        DeviCentralMind.Decision decision = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", false, true, false, false);
        assertEquals(DeviCentralMind.Route.LOCAL_LLM, decision.route);
    }

    @Test
    public void cloudRequiresBothConsentFlagsSeparately() {
        DeviCentralMind.Decision none = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", false, false, false, false);
        assertEquals(DeviCentralMind.Route.BLOCKED, none.route);
        assertEquals(DeviCentralMind.BLOCK_CLOUD_CONSENT, none.blockCode);
        assertTrue(none.needsCloudConsent());

        DeviCentralMind.Decision cloudOnly = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", false, false, true, false);
        assertEquals(DeviCentralMind.Route.BLOCKED, cloudOnly.route);
        assertEquals(DeviCentralMind.BLOCK_PAID_CONSENT, cloudOnly.blockCode);
        assertTrue(cloudOnly.needsCloudConsent());

        DeviCentralMind.Decision paidOnly = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", false, false, false, true);
        assertEquals(DeviCentralMind.BLOCK_CLOUD_CONSENT, paidOnly.blockCode);

        DeviCentralMind.Decision both = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", false, false, true, true);
        assertEquals(DeviCentralMind.Route.CLOUD, both.route);
        assertEquals(DeviCentralMind.BLOCK_NONE, both.blockCode);
    }

    @Test
    public void imageRequestsSkipLocalTextRulesAndUseCloudWhenConsented() {
        DeviCentralMind.Decision decision = DeviCentralMind.decideFor(
            "यह फोटो समझाओ", true, true, true, true);
        assertEquals(DeviCentralMind.Route.CLOUD, decision.route);
    }

    @Test
    public void cloudMasterSwitchOffBlocksCloudEvenWithConsents() {
        DeviCentralMind.Decision decision = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", true, false, true, true, false);
        assertEquals(DeviCentralMind.Route.BLOCKED, decision.route);
        assertEquals(DeviCentralMind.BLOCK_CLOUD_DISABLED, decision.blockCode);
        assertTrue(decision.reason.contains("master switch OFF"));
    }

    @Test
    public void cloudMasterSwitchOffStillAllowsLocalModelRoute() {
        DeviCentralMind.Decision decision = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", false, true, true, true, false);
        assertEquals(DeviCentralMind.Route.LOCAL_LLM, decision.route);
    }

    @Test
    public void cloudMasterSwitchDefaultEnabledKeepsConsentGate() {
        DeviCentralMind.Decision decision = DeviCentralMind.decideFor(
            "वेबसाइट बनाओ", false, false, true, true, true);
        assertEquals(DeviCentralMind.Route.CLOUD, decision.route);
    }
}
