package kr.ac.cau.hamstermind.net

import java.io.IOException
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import okhttp3.Request
import okio.Timeout
import retrofit2.Call
import retrofit2.CallAdapter
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit

/**
 * Lets [HamstermindApi] declare `suspend fun getMe(): ApiResult<MeDto>` instead
 * of returning the bare DTO and throwing on every non-2xx.
 *
 * Why an adapter rather than a `safeCall { }` wrapper at each call site: with a
 * wrapper, one forgotten call throws `HttpException` into a screen. Here the
 * interface itself cannot be called any other way.
 *
 * What it does NOT catch: a 2xx whose body does not match the DTO. That is a
 * contract mismatch — a bug in `net/dto/` — and it is rethrown so it crashes
 * loudly in dev instead of being disguised as a network error.
 */
internal class ApiResultCallAdapterFactory(
    private val errorMapper: ErrorMapper,
) : CallAdapter.Factory() {

    override fun get(
        returnType: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): CallAdapter<*, *>? {
        // A non-suspend `fun x(): ApiResult<T>` would block the caller's thread.
        check(getRawType(returnType) != ApiResult::class.java) {
            "Endpoints returning ApiResult must be `suspend` functions"
        }
        // A suspend function reaches Retrofit as Call<ApiResult<T>>.
        if (getRawType(returnType) != Call::class.java) return null
        val callType = getParameterUpperBound(0, returnType as ParameterizedType)
        if (getRawType(callType) != ApiResult::class.java) return null
        check(callType is ParameterizedType) { "ApiResult needs a type argument, e.g. ApiResult<MeDto>" }

        val successType = getParameterUpperBound(0, callType)
        return object : CallAdapter<Any, Call<ApiResult<Any>>> {
            override fun responseType(): Type = successType
            override fun adapt(call: Call<Any>): Call<ApiResult<Any>> =
                ApiResultCall(call, successType, errorMapper)
        }
    }
}

private class ApiResultCall<T : Any>(
    private val delegate: Call<T>,
    private val successType: Type,
    private val errorMapper: ErrorMapper,
) : Call<ApiResult<T>> {

    override fun enqueue(callback: Callback<ApiResult<T>>) {
        delegate.enqueue(object : Callback<T> {
            override fun onResponse(call: Call<T>, response: Response<T>) {
                callback.onResponse(this@ApiResultCall, Response.success(toResult(response)))
            }

            override fun onFailure(call: Call<T>, t: Throwable) {
                if (t is IOException) {
                    callback.onResponse(this@ApiResultCall, Response.success(ApiResult.NetworkError(t)))
                } else {
                    // A body that does not deserialise: see the class comment.
                    callback.onFailure(this@ApiResultCall, t)
                }
            }
        })
    }

    override fun execute(): Response<ApiResult<T>> {
        val result = try {
            toResult(delegate.execute())
        } catch (e: IOException) {
            ApiResult.NetworkError(e)
        }
        return Response.success(result)
    }

    private fun toResult(response: Response<T>): ApiResult<T> {
        if (!response.isSuccessful) {
            // string() can itself fail if the connection drops mid-body.
            val body = try {
                response.errorBody()?.string()
            } catch (_: IOException) {
                null
            }
            return errorMapper.map(response.code(), body)
        }
        val body = response.body()
        if (body != null) return ApiResult.Success(body)

        // Retrofit never runs the converter on a 204, so the two no-content
        // endpoints (DELETE /me, DELETE /me/showcase/{position}) land here.
        @Suppress("UNCHECKED_CAST")
        if (successType == Unit::class.java) return ApiResult.Success(Unit as T)

        return ApiResult.ApiError(
            ApiErrorCode.UNKNOWN,
            "HTTP ${response.code()} with no body where one was expected",
            response.code(),
        )
    }

    override fun clone(): Call<ApiResult<T>> = ApiResultCall(delegate.clone(), successType, errorMapper)
    override fun isExecuted(): Boolean = delegate.isExecuted
    override fun cancel() = delegate.cancel()
    override fun isCanceled(): Boolean = delegate.isCanceled
    override fun request(): Request = delegate.request()
    override fun timeout(): Timeout = delegate.timeout()
}
