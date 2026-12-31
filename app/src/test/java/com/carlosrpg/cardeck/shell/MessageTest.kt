package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.cluster.ClusterState
import com.carlosrpg.cardeck.cluster.Problem
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class MessageTest {
    @Test
    fun `a longer line stays longer, within limits`() {
        assertThat(messageMs("Só abaixo de 10 km/h")).isEqualTo(4_000)
        assertThat(messageMs("a".repeat(60))).isEqualTo(5_400)
        assertThat(messageMs("a".repeat(300))).isEqualTo(8_000)
    }

    @Test
    fun `only another app on the cluster is worth a line`() {
        val told = Problem.entries.filter { ClusterState(problem = it).isLost }
        assertThat(told).containsExactly(Problem.TAKEN, Problem.COVERED)
        assertThat(ClusterState().isLost).isFalse()
    }
}
