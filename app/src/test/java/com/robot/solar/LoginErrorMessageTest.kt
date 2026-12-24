package com.robot.solar

import com.robot.solar.viewmodel.LoginErrorMessage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

class LoginErrorMessageTest {
    @Test
    fun invalidLoginFieldsDoNotLookLikeServerFailure() {
        val error = HttpException(Response.error<Any>(422, "validation details".toResponseBody()))
        assertEquals(
            "登录信息格式不正确，请检查邮箱地址后重试",
            LoginErrorMessage.from(error)
        )
    }

    @Test
    fun authenticationFailuresKeepTheirSpecificMessages() {
        for ((code, expected) in mapOf(
            401 to "账号或密码错误",
            403 to "账号已停用或没有登录权限",
            500 to "登录服务暂时不可用，请稍后重试"
        )) {
            val error = HttpException(Response.error<Any>(code, "internal details".toResponseBody()))
            assertEquals(expected, LoginErrorMessage.from(error))
        }
    }

    @Test
    fun networkFailureUsesUserFacingMessage() {
        assertEquals(
            "无法连接服务器，请检查网络后重试",
            LoginErrorMessage.from(IOException("socket details"))
        )
    }

    @Test
    fun internalFailureDoesNotExposeExceptionText() {
        assertEquals(
            "登录服务暂时不可用，请稍后重试",
            LoginErrorMessage.from(IllegalStateException("internal details"))
        )
    }
}
