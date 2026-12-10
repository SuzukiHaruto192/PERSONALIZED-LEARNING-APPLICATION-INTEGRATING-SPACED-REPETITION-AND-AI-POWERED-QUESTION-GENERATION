using Frontend.DTO.Auth;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using System.Windows;

namespace Frontend.DTO
{
    static class APIClient
    {
        private const string BaseUrl = "http://localhost:8080";
        private const string LoginUrl = "/api/v1/auth/login";
        private const string RefreshUrl = "/api/v1/auth/refresh";
        private const string LogoutUrl = "/api/v1/auth/logout";

        private static readonly JsonSerializerOptions JsonOptions = new(JsonSerializerDefaults.Web);

        private static readonly HttpClient Http = new()
        {
            BaseAddress = new Uri(BaseUrl),
            Timeout = TimeSpan.FromSeconds(30)
        };

        // Client riêng cho /auth/refresh: backend yêu cầu KHÔNG gửi header Authorization
        private static readonly HttpClient RefreshHttp = new()
        {
            BaseAddress = new Uri(BaseUrl),
            Timeout = TimeSpan.FromSeconds(30)
        };

        // Chỉ cho một lần làm mới token chạy tại một thời điểm
        private static readonly SemaphoreSlim RefreshLock = new(1, 1);

        // Refresh token cũng hết hạn / bị thu hồi: MainWindow quay về màn hình đăng nhập
        public static event Action? SessionExpired;

        public static void SetToken(string? token)
        {
            Http.DefaultRequestHeaders.Authorization =
                token == null ? null : new AuthenticationHeaderValue("Bearer", token);
        }

        public static Task<APIResponse<TResponse>> PostAsync<TResponse>(string url, object body)
            => SendAsync<TResponse>(url, () => Http.PostAsJsonAsync(url, body, JsonOptions));

        public static Task<APIResponse<TResponse>> PutAsync<TResponse>(string url, object body)
            => SendAsync<TResponse>(url, () => Http.PutAsJsonAsync(url, body, JsonOptions));

        public static Task<APIResponse<TResponse>> PatchAsync<TResponse>(string url, object body)
            => SendAsync<TResponse>(url, () => Http.PatchAsJsonAsync(url, body, JsonOptions));

        public static Task<APIResponse<TResponse>> GetAsync<TResponse>(string url)
            => SendAsync<TResponse>(url, () => Http.GetAsync(url));

        // Backend trả 204 No Content khi xoá thành công
        public static Task<APIResponse<object>> DeleteAsync(string url)
            => SendAsync<object>(url, () => Http.DeleteAsync(url));

        // Đăng xuất: gửi kèm refresh token để máy chủ thu hồi luôn phiên đăng nhập.
        // Không báo "hết phiên" nếu token đã hết hạn sẵn, vì đằng nào cũng đang đăng xuất.
        public static Task<APIResponse<object>> LogoutAsync()
        {
            object body = Session.RefreshToken == null ? new { } : new { refreshToken = Session.RefreshToken };
            return SendAsync<object>(LogoutUrl, () => Http.PostAsJsonAsync(LogoutUrl, body, JsonOptions), notifyExpired: false);
        }

        private static async Task<APIResponse<TResponse>> SendAsync<TResponse>(
            string url, Func<Task<HttpResponseMessage>> send, bool notifyExpired = true)
        {
            try
            {
                string? tokenUsed = Session.Token;
                var response = await send();

                // Access token hết hạn: làm mới rồi gửi lại request đúng một lần
                if (response.StatusCode == HttpStatusCode.Unauthorized && CanRefresh(url))
                {
                    var outcome = await RefreshAsync(tokenUsed);
                    if (outcome == RefreshOutcome.Refreshed)
                    {
                        response.Dispose();
                        response = await send();
                    }
                    else if (outcome == RefreshOutcome.Expired && notifyExpired)
                    {
                        RaiseSessionExpired();
                    }
                }

                return await ReadAsync<TResponse>(response);
            }
            catch (HttpRequestException)
            {
                return new APIResponse<TResponse> { Code = -1, Message = "Không kết nối được tới máy chủ. Backend đã chạy chưa?" };
            }
            catch (TaskCanceledException)
            {
                return new APIResponse<TResponse> { Code = -1, Message = "Máy chủ phản hồi quá lâu." };
            }
        }

        private static async Task<APIResponse<TResponse>> ReadAsync<TResponse>(HttpResponseMessage response)
        {
            // Thành công mà không có body (204): coi như mã 1000
            if (response.IsSuccessStatusCode
                && (response.StatusCode == HttpStatusCode.NoContent || response.Content.Headers.ContentLength == 0))
                return new APIResponse<TResponse> { Code = ErrorCodes.Success };

            APIResponse<TResponse>? result = null;
            try
            {
                // Backend trả khung ApiResponse cả khi lỗi, nên luôn đọc body
                result = await response.Content.ReadFromJsonAsync<APIResponse<TResponse>>(JsonOptions);
            }
            catch (JsonException ex)
            {
                System.Diagnostics.Debug.WriteLine($"[API] Không đọc được JSON từ {response.RequestMessage?.RequestUri}: {ex.Message}");
            }

            result ??= new APIResponse<TResponse>();

            if (result.Code == 0 && string.IsNullOrWhiteSpace(result.Message))
                result.Message = "Không đọc được phản hồi từ máy chủ.";

            if (!response.IsSuccessStatusCode && string.IsNullOrWhiteSpace(result.Message))
                result.Message = $"Lỗi {(int)response.StatusCode} ({response.ReasonPhrase}) khi gọi {response.RequestMessage?.RequestUri}";

            return result;
        }

        #region Làm mới token
        private enum RefreshOutcome { Refreshed, Expired, Failed }

        // Đăng nhập sai mật khẩu cũng trả 401, không được đem đi refresh
        private static bool CanRefresh(string url)
            => Session.RefreshToken != null
               && !url.StartsWith(LoginUrl, StringComparison.OrdinalIgnoreCase)
               && !url.StartsWith(RefreshUrl, StringComparison.OrdinalIgnoreCase);

        private static async Task<RefreshOutcome> RefreshAsync(string? tokenUsed)
        {
            await RefreshLock.WaitAsync();
            try
            {
                // Request khác đã làm mới xong trong lúc chờ: dùng luôn token mới
                if (Session.Token != null && Session.Token != tokenUsed) return RefreshOutcome.Refreshed;

                // Phiên đã bị kết thúc (request khác đã báo hết phiên)
                string? refreshToken = Session.RefreshToken;
                if (Session.Token == null || refreshToken == null) return RefreshOutcome.Failed;

                HttpResponseMessage response;
                try
                {
                    response = await RefreshHttp.PostAsJsonAsync(RefreshUrl, new { refreshToken }, JsonOptions);
                }
                catch (Exception ex) when (ex is HttpRequestException || ex is TaskCanceledException)
                {
                    return RefreshOutcome.Failed;   // mất mạng: giữ phiên, để request báo lỗi kết nối
                }

                var result = await ReadAsync<AuthResponse>(response);
                if (result.IsSuccess && !string.IsNullOrEmpty(result.Data?.AccessToken))
                {
                    Session.Start(result.Data.AccessToken, result.Data.RefreshToken);
                    return RefreshOutcome.Refreshed;
                }

                // Refresh token hết hạn hoặc bị thu hồi: phải đăng nhập lại
                if (response.StatusCode == HttpStatusCode.Unauthorized || result.Code == ErrorCodes.Unauthenticated)
                {
                    Session.End();
                    return RefreshOutcome.Expired;
                }
                return RefreshOutcome.Failed;
            }
            finally
            {
                RefreshLock.Release();
            }
        }

        private static void RaiseSessionExpired()
        {
            var dispatcher = Application.Current?.Dispatcher;
            if (dispatcher == null || dispatcher.CheckAccess()) SessionExpired?.Invoke();
            else dispatcher.BeginInvoke(() => SessionExpired?.Invoke());
        }
        #endregion
    }
}
