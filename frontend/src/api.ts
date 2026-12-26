import axios from "axios";

const api = axios.create({ baseURL: "/api" });

function guestId() {
  let id = localStorage.getItem("guestId");
  if (!id || !/^guest-[a-fA-F0-9-]{12,56}$/.test(id)) {
    id = "guest-" + Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, "0")).join("");
    localStorage.setItem("guestId", id);
  }
  return id;
}

api.interceptors.request.use((config) => {
  const token = localStorage.getItem("token");
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  config.headers["X-Guest-Id"] = guestId();
  return config;
});

export default api;
export { guestId };
