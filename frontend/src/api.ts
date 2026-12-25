import axios from "axios";

const api = axios.create({ baseURL: "/api" });

function guestId() {
  let id = localStorage.getItem("guestId");
  if (!id) {
    id = "guest-" + Math.random().toString(16).slice(2) + Date.now().toString(16);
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
