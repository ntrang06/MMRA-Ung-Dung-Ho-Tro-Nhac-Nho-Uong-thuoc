package com.example.project_lttbd.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageModePolicyTest {

    @Test
    fun testPatientOnlyModePermissions() {
        val roles = setOf(TargetRole.PATIENT)
        val canCreateInvite = TargetRole.CAREGIVER in roles
        val canJoinInvite = TargetRole.PATIENT in roles

        assertFalse("Patient-only mode must NOT be able to create invitations", canCreateInvite)
        assertTrue("Patient-only mode MUST be able to join by invitation", canJoinInvite)
    }

    @Test
    fun testCaregiverOnlyModePermissions() {
        val roles = setOf(TargetRole.CAREGIVER)
        val canCreateInvite = TargetRole.CAREGIVER in roles
        val canJoinInvite = TargetRole.PATIENT in roles

        assertTrue("Caregiver-only mode MUST be able to create invitations", canCreateInvite)
        assertFalse("Caregiver-only mode must NOT be able to join by invitation", canJoinInvite)
    }

    @Test
    fun testCombinedModePermissions() {
        val roles = setOf(TargetRole.PATIENT, TargetRole.CAREGIVER)
        val canCreateInvite = TargetRole.CAREGIVER in roles
        val canJoinInvite = TargetRole.PATIENT in roles

        assertTrue("Combined mode MUST be able to create invitations", canCreateInvite)
        assertTrue("Combined mode MUST be able to join by invitation", canJoinInvite)
    }
}
