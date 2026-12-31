package com.carlosrpg.cardeck.cards

import app.jconfig.carbus.carinfo.ClimateSwitch
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.Item
import com.carlosrpg.cardeck.car.Reason
import com.carlosrpg.cardeck.car.Verdict
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.jupiter.api.Test

class AnswersTest {
    private val fan = R.string.car_fan
    private val ac = R.string.car_ac

    @Test
    fun `only a tap that has something to say gets an answer`() {
        assertThat(answerTo(fan, Verdict.Allowed())).isNull()
        assertThat(answerTo(fan, Verdict.Allowed(Reason.TOO_FAST))?.text).isEqualTo(R.string.refused_speed)
        assertThat(answerTo(fan, Verdict.Confirm)?.text).isEqualTo(R.string.confirm_off)
        assertThat(answerTo(fan, Verdict.Refused(Reason.NO_VALUE))?.text).isEqualTo(R.string.refused_no_value)
    }

    @Test
    fun `the last answer stands where its tap was`() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val answers = Answers(scope)
        val refuse = suspend { Verdict.Refused(Reason.NOT_CONNECTED) }
        answers.tell(fan, refuse)
        assertThat(answers[fan]).isEqualTo(R.string.refused_not_connected)
        assertThat(answers[ac]).isNull()
        answers.tell(ac, refuse)
        assertThat(answers[fan]).isNull()
        assertThat(answers[ac]).isNotNull()
        // One that goes through has nothing to say, and takes the last away.
        answers.tell(fan) { Verdict.Allowed() }
        assertThat(answers[ac]).isNull()
        answers.tell(fan, refuse)
        answers.forget()
        assertThat(answers[fan]).isNull()
        scope.cancel()
    }

    @Test
    fun `the climate is on or off as the car says, not as was asked`() {
        fun read(on: Boolean) = mapOf(Item.CLIMATE to listOf(ClimateSwitch.POWER.command(on)))
        // Asked to go off, and the car still says on.
        assertThat(climateReads(CarState(climateOn = false), read(true))).isTrue()
        assertThat(climateReads(CarState(climateOn = true), emptyMap())).isNull()
        // Too long without an answer: the last raw value is an old one.
        assertThat(climateReads(CarState(), read(true))).isNull()
    }
}
