package com.wakedna.alarm.ui.ringing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wakedna.alarm.domain.VocabQuizState
import com.wakedna.alarm.ui.theme.WakeMint
import com.wakedna.alarm.ui.theme.WakeOrange
import com.wakedna.alarm.ui.theme.WakeRed

@Composable
fun VocabQuizSection(
    quizState: VocabQuizState,
    onSelectOption: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val question = quizState.currentQuestion

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xCC161A26),
        border = BorderStroke(1.dp, Color(0x44FFFFFF))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "四级单词停铃挑战 · 进度 ${quizState.correctCount} / ${quizState.requiredCount}",
                color = WakeOrange,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = question.word.word,
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )

            if (question.word.phonetic.isNotBlank()) {
                Text(
                    text = question.word.phonetic,
                    color = Color(0xFFB7C0D6),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            if (!quizState.lastFeedback.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = quizState.lastFeedback,
                    color = if (quizState.lastAnswerWasWrong) WakeRed else WakeMint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                question.options.forEachIndexed { index, optionText ->
                    val prefix = ('A' + index).toString()
                    Button(
                        onClick = { onSelectOption(index) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF252B3D),
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = "$prefix. $optionText",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Start
                        )
                    }
                }
            }
        }
    }
}
